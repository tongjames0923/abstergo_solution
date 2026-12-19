package com.tbs.sql.datasource.interceptor.impl;

import com.tbs.common.annotation.DynamicConfig;
import com.tbs.common.util.base.StrUtil;
import com.tbs.sql.datasource.interceptor.JdbcExecutionInterceptor;
import com.tbs.sql.datasource.model.InterceptVerdict;
import com.tbs.sql.datasource.model.JdbcConnectionContext;
import com.tbs.sql.datasource.model.JdbcExecuteContext;
import lombok.Getter;
import org.jetbrains.annotations.NotNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 数据库连接准入限流器——只做一个 Hikari 给不了的闸门：在途数上限 + 秒拒。
 * <p>
 * 定位：连接数上限交给 Hikari {@code maximum-pool-size}、获取连接的等待超时交给 Hikari {@code connection-timeout}。
 * 本类<b>不再</b>自己数许可、也不再自己 {@code tryAcquire(timeout)}（那两点与 Hikari 重复，且易踩 {@code permits>pool} 倒挂）。
 * 它只保留独有的价值：限制「单个数据源上同时在途（已放行、尚未归还）的连接请求数」，一旦超过 {@code maxWaiters} 就<b>立即拒绝</b>（0 等待），
 * 避免在 Hikari 前堆出无法被服务的深队列。多数据源下按数据源 ID 独立计数，全局在途总量上限约为「数据源数量 × maxWaiters」。
 * </p>
 * <p>
 * 工作机制：
 * <ol>
 *   <li>{@link #interceptConnection}：按数据源 ID 把「在途计数」+1；若加完超过 {@code maxWaiters}，则回退并<b>秒拒</b>
 *       （计 {@code deniedQueue}），否则放行——真正的连接分配与等待交给后面的 Hikari；</li>
 *   <li>{@link #onConnectionRelease}（Connection.close 或借出失败时由框架回调）：同一数据源在途计数 -1，与放行配对。</li>
 * </ol>
 * 因此 {@code maxWaiters} ≈ Hikari 正在服务的连接(≈pool-size) + 允许排在 Hikari 获取队列里的总量，
 * 建议取 {@code pool-size} 加一定余量（如 pool=20 → maxWaiters=100）。阈值设为非正数表示关闭本闸门（全部放行、不计数）。
 * </p>
 * <p>
 * 动态配置：{@code maxWaiters} 字段标注 {@link DynamicConfig}，由 common 的动态配置绑定器
 * （{@code DynamicConfigBinder}）在启动时按 {@code tbs.sql.conn-limit.max-waiters} 初绑、
 * 并在 Nacos 刷新时热更新。之所以只改可变字段而非用 {@code @RefreshScope} 重建 Bean：
 * {@code inflightMap}/{@code deniedQueue} 是有状态计数，重建会丢失在途配对导致计数错乱，
 * 故复用同一实例、仅替换阈值。
 * </p>
 * <p>
 * ponytail: 在途计数在放行时 +1、在归还时 -1；若业务借连接后不 close（未用 try-with-resources）会导致计数虚高、
 * 提前触发秒拒，依赖调用方归还纪律。阈值软上限（并发下有极小概率瞬时超出 1~2，作为 shed 足够，不做精确配额）。
 * 累计拒绝计数进程级单调递增，压测接口读取"运行前后差值"。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class ConnectionAdmissionLimiter implements JdbcExecutionInterceptor {

    /** 连接准入限流专用日志器，用独立名称便于单独配置日志级别。 */
    private static final Logger CONN_LIMIT_LOG = LoggerFactory.getLogger("datasource.connection.limiter");

    /**
     * 单个数据源同时在途（已放行、尚未归还）的连接请求数上限；非正数表示关闭本闸门。
     * 超过阈值即快速拒绝（负载 shedding），标注 {@link DynamicConfig} 支持配置中心热更新。
     */
    @Getter
    @DynamicConfig("tbs.sql.conn-limit.max-waiters")
    private volatile int maxWaiters;

    /** 按数据源 ID 分组的在途计数，用于快速回退。 */
    private final ConcurrentHashMap<String, AtomicInteger> inflightMap = new ConcurrentHashMap<>();

    /** 累计秒拒次数（在途超限拒绝），进程级单调递增，供压测接口读取前后差值。 */
    private final AtomicLong deniedQueue = new AtomicLong(0);

    /**
     * 创建准入限流器。
     *
     * @param maxWaiters 单个数据源在途请求数上限；非正数表示关闭限流
     */
    public ConnectionAdmissionLimiter(int maxWaiters) {
        this.maxWaiters = maxWaiters;
        CONN_LIMIT_LOG.info("[初始化] 准入限流器: maxWaiters={}", maxWaiters);
    }

    /**
     * 连接获取阶段：按数据源累加在途计数，超过阈值立即秒拒。
     *
     * @param context 连接获取上下文
     * @return 未超限返回放行，超限返回拒绝
     */
    @Override
    public InterceptVerdict interceptConnection(JdbcConnectionContext context) {
        // 读取一次易变阈值到局部变量，避免同一次判定里读到两个不同的 maxWaiters
        int limit = this.maxWaiters;
        if (limit <= 0) {
            return InterceptVerdict.allow();
        }

        AtomicInteger inflight = getInflightByDatasourceId(context);

        int cur = inflight.incrementAndGet();
        if (cur > limit) {
            // 回退本次占用并秒拒：不进入 Hikari 队列，避免堆出无法被服务的深队列
            inflight.decrementAndGet();
            long total = deniedQueue.incrementAndGet();
            CONN_LIMIT_LOG.warn("[准入] 拒绝(在途超限{}): dsId={}, thread={}, 累计拒绝={}", limit,
                context.getDataSourceId(), context.getThreadName(), total);
            return InterceptVerdict.deny("datasource.intercept.connection.queue.overload");
        }
        // 放行：连接分配与等待交给后面的 Hikari；在途计数留待 onConnectionRelease 归还
        CONN_LIMIT_LOG.debug("[准入] 放行: dsId={}, thread={}, 在途={}/{}", context.getDataSourceId(),
            context.getThreadName(), cur, limit);
        return InterceptVerdict.allow();
    }

    /**
     * 取指定数据源的在途计数器，数据源 ID 为空时归到默认分组。
     *
     * @param context 连接获取上下文
     * @return 该数据源对应的在途计数器
     */
    private @NotNull AtomicInteger getInflightByDatasourceId(JdbcConnectionContext context) {
        String dsId = context.getDataSourceId();
        if (StrUtil.isEmpty(dsId)) {
            dsId = "default";
        }
        return inflightMap.computeIfAbsent(dsId, k -> new AtomicInteger(0));
    }

    /**
     * 连接归还阶段：对应数据源在途计数减一，与放行配对。
     *
     * @param context 与获取阶段相同的连接上下文
     */
    @Override
    public void onConnectionRelease(JdbcConnectionContext context) {
        // 读取一次易变阈值到局部变量，避免同一次判定里读到两个不同的 maxWaiters
        int limit = this.maxWaiters;
        if (limit <= 0) {
            return;
        }

        AtomicInteger inflight = getInflightByDatasourceId(context);
        int cur = inflight.decrementAndGet();
        CONN_LIMIT_LOG.debug("[归还] 在途-1: dsId={}, thread={}, 在途={}/{}", context.getDataSourceId(),
            context.getThreadName(), cur, maxWaiters);
    }

    /**
     * SQL 执行阶段不拦截，本类只负责连接准入。
     *
     * @param context 执行上下文
     * @return 始终放行
     */
    @Override
    public InterceptVerdict interceptExecution(JdbcExecuteContext context) {
        return InterceptVerdict.allow();
    }

    /**
     * 获取累计秒拒次数（在途超限拒绝）。
     *
     * @return 进程级单调递增的拒绝累计计数
     */
    public long getDeniedQueueTotal() {
        return deniedQueue.get();
    }

}
