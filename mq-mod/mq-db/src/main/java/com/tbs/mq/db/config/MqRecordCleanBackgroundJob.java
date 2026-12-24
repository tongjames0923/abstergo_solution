package com.tbs.mq.db.config;

import com.tbs.common.delegate.IBackgroundJob;
import com.tbs.common.provider.vo.InstanceMeta;
import com.tbs.mq.db.config.property.MqRecordCleanProperty;
import com.tbs.mq.v2.core.IMqRecorder;
import lombok.extern.slf4j.Slf4j;

import java.util.Date;
import java.util.List;

/**
 * MQ 记录过期清理后台任务（外部调度触发桥接）
 * <p>
 * 实现 {@link IBackgroundJob}，由外部调度平台（如 xxl-job 的 {@code runningBackGroundJobHandler} 经
 * {@code RunningBackGroundExecutor}）按时间轮高频轮询触发。因该 handler 统一驱动所有后台任务、无单任务周期，
 * 本组件在 {@link #execute()} 内按 {@code tbs.mq.clean.clean-interval-millis} 自行节流（默认一天一次），
 * 避免高频轮询反复全表扫描删除压垮数据库；到期才按统一的过期分界时间驱动容器内全部 {@link IMqRecorder} 清理。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class MqRecordCleanBackgroundJob implements IBackgroundJob {

    /**
     * 一天毫秒数
     */
    private static final long DAY_MILLIS = 24L * 60 * 60 * 1000;

    /**
     * 容器内全部记录器实现（内存 / DB / Redis）
     */
    private final List<IMqRecorder<?, ?>> recorders;

    /**
     * 清理配置：过期分界时间参数化来源
     */
    private final MqRecordCleanProperty property;

    /**
     * 实例标识：作为 RouteMeta 业务坐标后缀，供集中调度器区分同一任务在各实例上的副本
     */
    private final String instanceId;

    /**
     * 上次实际执行清理的时间戳（毫秒），用于高频轮询下的节流
     */
    private volatile long lastCleanTime;

    /**
     * 构造记录清理后台任务
     *
     * @param recorders  记录器实现列表，不为空
     * @param property   清理配置，不为空
     * @param instanceId 当前进程实例标识，不为空
     */
    public MqRecordCleanBackgroundJob(List<IMqRecorder<?, ?>> recorders, MqRecordCleanProperty property,
        String instanceId) {
        this.recorders = recorders;
        this.property = property;
        this.instanceId = instanceId;
    }

    /**
     * 任务名称
     *
     * @return 后台任务注册名
     */
    @Override
    public String name() {
        return "mqRecordClean";
    }

    /**
     * 路由元信息：business 携带实例标识，远端经一次 RouteMeta RPC 即可区分各实例副本
     *
     * @return 实例元信息
     */
    @Override
    public InstanceMeta getMeta() {
        return IBackgroundJob.super.getMeta().setBusiness(name() + "." + instanceId)
            .setClassFullName(getClass().getName());
    }

    /**
     * 任务描述
     *
     * @return 后台任务描述
     */
    @Override
    public String description() {
        return "MQ记录过期清理";
    }

    /**
     * 触发一轮记录清理：受节流间隔保护（时间轮高频轮询，仅到期才真正清理），
     * 显式 availableTime 优先，否则按 now - retentionDays 计算过期分界时间，驱动全部记录器清理
     * <p>
     * ponytail: 节流时间戳为进程内状态，多实例部署时为"每实例每天一次"而非"全集群每天一次"；
     * DB 清理幂等（重复删 0 行），若需严格全集群单次，升级路径为以分布式锁/DB 标记替代本地时间戳。
     * </p>
     */
    @Override
    public synchronized void execute() {
        long now = System.currentTimeMillis();
        long interval = property.getCleanIntervalMillis() > 0 ? property.getCleanIntervalMillis() : DAY_MILLIS;
        if (now - lastCleanTime < interval) {
            log.debug("[MQ-v2] record clean skipped by throttle, intervalMs={}", interval);
            return;
        }
        Date availableTime = property.getAvailableTime() != null ? property.getAvailableTime()
            : new Date(now - property.getRetentionDays() * DAY_MILLIS);
        log.info("[MQ-v2] record clean trigger, availableTime={}, recorderCount={}", availableTime, recorders.size());
        for (IMqRecorder<?, ?> recorder : recorders) {
            try {
                recorder.clean(availableTime);
            } catch (Exception e) {
                log.error("[MQ-v2] record clean failed, recorder={}", recorder.getClass().getName(), e);
            }
        }
        lastCleanTime = now;
    }
}
