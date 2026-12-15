package com.tbs.sql.datasource.context;

import com.tbs.common.error.AssertUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.function.Supplier;

/**
 * SQL 数据源上下文：在线程内保存当前执行 SQL 对应的数据源标识（如实体 {@code @Table.catalog}）。
 *
 * <p>用于在实体元数据解析结果与方言选择、后续多数据源路由之间传递数据源标识。
 * 未设置时表示使用默认数据源，调用方可通过 {@link #callWith(String, Supplier)} 临时绑定并在结束后恢复。</p>
 *
 * <h3>注意事项</h3>
 * <ul>
 *   <li>数据源标识为空或空白时不会覆盖当前线程已有的上下文</li>
 *   <li>绑定仅在当前线程有效，跨线程池执行需由调用方显式传递</li>
 * </ul>
 *
 * @author abstergo
 * @since 3.0.0
 */
public final class SqlSourceContext {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(SqlSourceContext.class);

    /**
     * 当前线程绑定的数据源标识
     */
    private static final ThreadLocal<String> CURRENT = new ThreadLocal<>();

    private SqlSourceContext() {
    }

    /**
     * 获取当前线程绑定的数据源标识。
     *
     * @return 已归一化的数据源标识，未设置时返回 null
     */
    public static String current() {
        String value = CURRENT.get();
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 在指定数据源标识下执行动作，结束后恢复原上下文。
     *
     * <p>传入标识为空或空白时保持当前上下文不变。</p>
     *
     * @param dataSourceId 数据源标识，可为 null 或空白
     * @param action       执行动作，不能为 null
     * @param <T>          返回值类型
     * @return 动作返回值
     */
    public static <T> T callWith(String dataSourceId, Supplier<T> action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        String normalized = normalize(dataSourceId);
        if (normalized == null) {
            return action.get();
        }
        String previous = CURRENT.get();
        CURRENT.set(normalized);
        log.debug("绑定SQL数据源上下文：dataSourceId={}, previousDataSourceId={}, thread={}",
            normalized, previous == null ? "default" : previous, Thread.currentThread().getName());
        try {
            return action.get();
        } finally {
            if (previous == null) {
                CURRENT.remove();
            } else {
                CURRENT.set(previous);
            }
            log.debug("恢复SQL数据源上下文：dataSourceId={}, restoredDataSourceId={}, thread={}",
                normalized, previous == null ? "default" : previous, Thread.currentThread().getName());
        }
    }

    /**
     * 在指定数据源标识下执行动作，结束后恢复原上下文。
     *
     * <p>传入标识为空或空白时保持当前上下文不变。</p>
     *
     * @param dataSourceId 数据源标识，可为 null 或空白
     * @param action       执行动作，不能为 null
     */
    public static void runWith(String dataSourceId, Runnable action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        callWith(dataSourceId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 归一化数据源标识，去除首尾空白。
     *
     * @param dataSourceId 原始数据源标识
     * @return 归一化后的标识，空白时返回 null
     */
    private static String normalize(String dataSourceId) {
        if (dataSourceId == null) {
            return null;
        }
        String trimmed = dataSourceId.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
