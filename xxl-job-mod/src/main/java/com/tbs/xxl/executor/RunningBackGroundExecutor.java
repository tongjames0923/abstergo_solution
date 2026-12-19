package com.tbs.xxl.executor;

import com.tbs.common.delegate.IBackgroundJob;
import com.tbs.common.provider.IRegisterContributor;
import com.tbs.common.provider.IRegistryCenter;
import com.tbs.common.provider.vo.InstanceProxy;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.xxl.config.property.XxlJobProperty;
import com.xxl.job.core.context.XxlJobHelper;
import com.xxl.job.core.handler.annotation.XxlJob;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 后台任务执行器，用于执行所有 IBackgroundJob 类型的实例
 * <p>
 * 该执行器通过 XXL-JOB 调度框架触发：接入注册中心时聚合本地 Spring 与 Dubbo 远端的全部
 * {@link IBackgroundJob} 实例并按任务名去重（本地优先），未接入注册中心时回退本地容器扫描；
 * 任务按配置的并行度交由固定大小线程池有界并行执行，整批完成后返回。
 * </p>
 *
 * @author abstergo
 */
@Slf4j
public class RunningBackGroundExecutor implements DisposableBean {

    /**
     * 默认后台任务并行线程数
     */
    private static final int DEFAULT_BACKGROUND_JOB_THREADS = 4;

    /**
     * 销毁时等待任务结束的最长毫秒数
     */
    private static final long SHUTDOWN_AWAIT_MILLIS = 30_000L;

    /**
     * 后台任务并行执行线程池
     */
    private final ExecutorService executor;

    /**
     * 注册中心提供器，为空表示仅本地扫描
     */
    private final ObjectProvider<IRegistryCenter> registryCenterProvider;

    /**
     * 无参构造：默认 4 线程，仅本地扫描（兼容外部自定义 Bean 与旧调用）
     */
    public RunningBackGroundExecutor() {
        this(DEFAULT_BACKGROUND_JOB_THREADS, null);
    }

    /**
     * 构造后台任务执行器
     *
     * @param property               xxl-job 配置属性，可空
     * @param registryCenterProvider 注册中心提供器，可空表示不接入注册中心
     */
    public RunningBackGroundExecutor(XxlJobProperty property,
        ObjectProvider<IRegistryCenter> registryCenterProvider) {
        this(resolveThreads(property == null ? null : property.getBackgroundJobThreads()), registryCenterProvider);
    }

    /**
     * 构造后台任务执行器
     *
     * @param threads                并行线程数
     * @param registryCenterProvider 注册中心提供器
     */
    private RunningBackGroundExecutor(int threads, ObjectProvider<IRegistryCenter> registryCenterProvider) {
        this.executor = Executors.newFixedThreadPool(threads, new BackgroundJobThreadFactory());
        this.registryCenterProvider = registryCenterProvider;
        log.info("后台任务执行器初始化: 并行线程数={}", threads);
    }

    /**
     * XXL-JOB 任务处理程序，执行所有后台任务
     * <p>
     * 汇总本地与远端后台任务，按任务名去重后提交固定大小线程池并行执行，整批完成后返回；
     * 单个任务异常在子线程捕获为结果对象，不阻断其他任务，由当前线程统一写入 XXL-JOB 日志。
     * </p>
     */
    @XxlJob("runningBackGroundJobHandler")
    public void runningBackGroundJobHandler() {
        /* 收集并去重本地与远端后台任务 */
        List<JobEntry> jobs = collectJobs();
        if (CollUtil.isEmpty(jobs)) {
            XxlJobHelper.log("No background jobs found.");
            return;
        }
        List<Future<JobResult>> futures = new ArrayList<>(jobs.size());
        /* 提交整批任务到固定大小线程池，由当前线程等待全部完成 */
        for (JobEntry entry : jobs) {
            XxlJobHelper.log("Executing background job: task={}, description={}, source={}, coordinate={}",
                entry.taskName(), entry.job().description(), entry.source(), entry.coordinate());
            Callable<JobResult> task = () -> runJob(entry);
            futures.add(executor.submit(task));
        }
        for (int i = 0; i < jobs.size(); i++) {
            JobEntry entry = jobs.get(i);
            Future<JobResult> future = futures.get(i);
            try {
                logJobResult(future.get());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                cancelRemaining(futures, i);
                XxlJobHelper.log("Background job batch interrupted, task={} cancelled.", entry.taskName());
                return;
            } catch (ExecutionException e) {
                Throwable cause = e.getCause() == null ? e : e.getCause();
                log.error("后台任务执行异常: task={}, source={}, coordinate={}", entry.taskName(), entry.source(),
                    entry.coordinate(), cause);
                XxlJobHelper.log("Background job error: task={}, source={}, coordinate={}", entry.taskName(),
                    entry.source(), entry.coordinate());
                XxlJobHelper.log(cause);
            }
        }
    }

    /**
     * 收集后台任务：接入注册中心时聚合全部贡献者，否则回退本地容器扫描
     *
     * @return 去重后的后台任务条目列表
     */
    private List<JobEntry> collectJobs() {
        IRegistryCenter registryCenter = resolveRegistryCenter();
        if (registryCenter == null) {
            return collectLocalJobs();
        }
        List<IRegisterContributor> contributors;
        try {
            contributors = registryCenter.getAllContributors();
        } catch (Exception e) {
            log.warn("注册中心贡献者获取失败，回退本地后台任务扫描", e);
            return collectLocalJobs();
        }
        Map<String, JobEntry> jobs = new LinkedHashMap<>();
        for (IRegisterContributor contributor : contributors) {
            try {
                List<InstanceProxy> proxies = contributor
                    .getAllInstanceByTypeAndBusinessAndVersion(IBackgroundJob.class, null, null);
                if (CollUtil.isEmpty(proxies)) {
                    continue;
                }
                for (InstanceProxy proxy : proxies) {
                    if (proxy == null || !(proxy.getInstance() instanceof IBackgroundJob job)) {
                        continue;
                    }
                    String targetType = StrUtil.isNotBlank(proxy.getTargetTypeFullName())
                        ? proxy.getTargetTypeFullName() : proxy.getInstance().getClass().getName();
                    addJob(jobs, job, contributor.getContributorId(), proxy.getBusiness(), proxy.getVersion(),
                        targetType);
                }
            } catch (Exception e) {
                log.warn("后台任务来源发现失败，已跳过: source={}, 原因={}", contributor.getContributorId(),
                    e.getMessage(), e);
            }
        }
        return new ArrayList<>(jobs.values());
    }

    /**
     * 本地容器扫描收集后台任务（注册中心不可用时回退）
     *
     * @return 去重后的后台任务条目列表
     */
    private List<JobEntry> collectLocalJobs() {
        Collection<IBackgroundJob> localJobs = SpringUtil.getBeansByTypeSafe(IBackgroundJob.class);
        if (CollUtil.isEmpty(localJobs)) {
            return CollUtil.emptyList();
        }
        Map<String, JobEntry> jobs = new LinkedHashMap<>();
        for (IBackgroundJob job : localJobs) {
            addJob(jobs, job, "spring", null, null, job.getClass().getName());
        }
        return new ArrayList<>(jobs.values());
    }

    /**
     * 将任务加入去重集合，同任务名 + 同坐标保留先命中项（本地优先）并告警；
     * 不同坐标视为不同实例/业务的任务副本，均保留执行
     *
     * @param jobs       任务集合，按任务名 + 坐标索引
     * @param job        后台任务
     * @param source     来源标识
     * @param business   业务线坐标，可空
     * @param version    版本坐标，可空
     * @param targetType 实现类名
     */
    private void addJob(Map<String, JobEntry> jobs, IBackgroundJob job, String source, String business,
        String version, String targetType) {
        String name = job.name();
        String taskName = StrUtil.isBlank(name) ? targetType : name;
        JobEntry entry = new JobEntry(job, taskName, source, business, version, targetType);
        String jobKey = taskName + "@" + coordinateOf(business, version);
        JobEntry existing = jobs.putIfAbsent(jobKey, entry);
        if (existing == null) {
            return;
        }
        log.warn("发现重复后台任务，已跳过: task={}, source={}, coordinate={}, target={}，保留 source={}, coordinate={}, target={}",
            taskName, source, coordinateOf(business, version), targetType, existing.source(),
            existing.coordinate(), existing.targetType());
    }

    /**
     * 在子线程中执行单个后台任务并封装结果
     *
     * @param entry 后台任务条目
     * @return 任务执行结果
     */
    private JobResult runJob(JobEntry entry) {
        long start = System.currentTimeMillis();
        try {
            entry.job().execute();
            return new JobResult(entry, System.currentTimeMillis() - start, null);
        } catch (Exception e) {
            log.error("后台任务执行失败: task={}, source={}, coordinate={}", entry.taskName(), entry.source(),
                entry.coordinate(), e);
            return new JobResult(entry, System.currentTimeMillis() - start, e);
        }
    }

    /**
     * 在当前（handler）线程写入单个任务的执行结果日志
     *
     * @param result 任务执行结果
     */
    private void logJobResult(JobResult result) {
        JobEntry entry = result.entry();
        if (result.error() == null) {
            XxlJobHelper.log("Background job completed: task={}, description={}, source={}, coordinate={}, costMs={}",
                entry.taskName(), entry.job().description(), entry.source(), entry.coordinate(), result.costMs());
            return;
        }
        XxlJobHelper.log("Background job error: task={}, description={}, source={}, coordinate={}, costMs={}",
            entry.taskName(), entry.job().description(), entry.source(), entry.coordinate(), result.costMs());
        XxlJobHelper.log(result.error());
    }

    /**
     * 取消剩余未完成任务
     *
     * @param futures    任务执行凭证列表
     * @param fromIndex  起始下标（含）
     */
    private void cancelRemaining(List<Future<JobResult>> futures, int fromIndex) {
        for (int i = fromIndex; i < futures.size(); i++) {
            futures.get(i).cancel(true);
        }
    }

    /**
     * 解析注册中心，未接入或获取失败时返回 null
     *
     * @return 注册中心实例，不可用时为 null
     */
    private IRegistryCenter resolveRegistryCenter() {
        if (registryCenterProvider == null) {
            return null;
        }
        try {
            return registryCenterProvider.getIfAvailable();
        } catch (Exception e) {
            log.warn("注册中心获取失败，回退本地后台任务扫描", e);
            return null;
        }
    }

    /**
     * 解析并行线程数，非法值回退默认值
     *
     * @param configured 配置的并行线程数，可空
     * @return 有效并行线程数
     */
    private static int resolveThreads(Integer configured) {
        if (configured == null || configured <= 0) {
            log.warn("后台任务并行线程数配置非法（{}），回退默认值 {}", configured, DEFAULT_BACKGROUND_JOB_THREADS);
            return DEFAULT_BACKGROUND_JOB_THREADS;
        }
        return configured;
    }

    /**
     * 格式化坐标用于日志展示
     *
     * @param business 业务线坐标，可空
     * @param version  版本坐标，可空
     * @return 坐标文本
     */
    private static String coordinateOf(String business, String version) {
        return (StrUtil.isBlank(business) ? "-" : business) + "/" + (StrUtil.isBlank(version) ? "-" : version);
    }

    /**
     * 销毁执行器：等待已提交任务结束，超时后强制关闭
     */
    @Override
    public void destroy() {
        executor.shutdown();
        try {
            if (!executor.awaitTermination(SHUTDOWN_AWAIT_MILLIS, TimeUnit.MILLISECONDS)) {
                executor.shutdownNow();
            }
        } catch (InterruptedException e) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 后台任务条目
     *
     * @param job        后台任务
     * @param taskName   任务名（去重键）
     * @param source     来源标识
     * @param business   业务线坐标，可空
     * @param version    版本坐标，可空
     * @param targetType 实现类名
     */
    private record JobEntry(IBackgroundJob job, String taskName, String source, String business, String version,
        String targetType) {

        /**
         * 格式化坐标用于日志展示
         *
         * @return 坐标文本
         */
        private String coordinate() {
            return coordinateOf(business, version);
        }
    }

    /**
     * 后台任务执行结果
     *
     * @param entry  任务条目
     * @param costMs 执行耗时（毫秒）
     * @param error  执行异常，成功为 null
     */
    private record JobResult(JobEntry entry, long costMs, Exception error) {
    }

    /**
     * 后台任务执行线程工厂
     */
    private static final class BackgroundJobThreadFactory implements ThreadFactory {

        /**
         * 线程序号
         */
        private final AtomicInteger sequence = new AtomicInteger(1);

        /**
         * 创建后台任务执行线程
         *
         * @param runnable 线程执行体
         * @return 后台任务线程
         */
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "background-job-" + sequence.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        }
    }
}
