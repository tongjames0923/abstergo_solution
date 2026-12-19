package com.tbs.sql.datasource.context;

import com.tbs.common.error.AssertUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Callable;
import java.util.function.Supplier;

/**
 * SQL 数据源上下文：在线程内保存当前执行 SQL 对应的数据源标识（如实体 {@code @Table.catalog}）。
 *
 * <p>用于在实体元数据解析结果与方言选择、多数据源路由之间传递数据源标识。
 * 未设置时表示使用默认数据源，调用方可通过 {@link #callWith(String, Supplier)} 临时绑定并在结束后恢复。</p>
 *
 * <h3>注意事项</h3>
 * <ul>
 *   <li>数据源标识为空或空白时不会覆盖当前线程已有的上下文</li>
 *   <li>需要显式切换为默认数据源时使用 {@link #callWithExplicit(String, Supplier)}，会临时清空当前上下文</li>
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
        return switchWith(normalized, action, false);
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
     * 在显式指定的数据源标识下执行动作，结束后恢复原上下文。
     *
     * <p>与 {@link #callWith(String, Supplier)} 的区别：传入标识为空或空白时视为显式切换到默认数据源，
     * 会临时清空当前线程已有上下文，避免默认源 Mapper 在其它源上下文中错误串用目标数据源。</p>
     *
     * @param dataSourceId 数据源标识，为空或空白表示默认数据源
     * @param action       执行动作，不能为 null
     * @param <T>          返回值类型
     * @return 动作返回值
     */
    public static <T> T callWithExplicit(String dataSourceId, Supplier<T> action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        return switchWith(normalize(dataSourceId), action, true);
    }

    /**
     * 在显式指定的数据源标识下执行动作，结束后恢复原上下文。
     *
     * <p>传入标识为空或空白时视为显式切换到默认数据源，会临时清空当前线程已有上下文。</p>
     *
     * @param dataSourceId 数据源标识，为空或空白表示默认数据源
     * @param action       执行动作，不能为 null
     */
    public static void runWithExplicit(String dataSourceId, Runnable action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        callWithExplicit(dataSourceId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 捕获当前线程的数据源上下文并包装任务，供线程池/异步执行时恢复相同上下文。
     *
     * <p>捕获值为 null（默认数据源）时，包装后的任务会显式以默认数据源执行并恢复执行线程原上下文。</p>
     *
     * @param action 待包装任务，不能为 null
     * @return 携带捕获上下文的 Runnable
     */
    public static Runnable wrap(Runnable action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        String captured = current();
        return () -> runWithExplicit(captured, action);
    }

    /**
     * 捕获当前线程的数据源上下文并包装供应器，供线程池/异步执行时恢复相同上下文。
     *
     * @param action 待包装供应器，不能为 null
     * @param <T>    返回值类型
     * @return 携带捕获上下文的 Supplier
     */
    public static <T> Supplier<T> wrap(Supplier<T> action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        String captured = current();
        return () -> callWithExplicit(captured, action);
    }

    /**
     * 捕获当前线程的数据源上下文并包装可返回值的异步任务。
     *
     * @param action 待包装任务，不能为 null
     * @param <T>    返回值类型
     * @return 携带捕获上下文的 Callable
     */
    public static <T> Callable<T> wrap(Callable<T> action) {
        AssertUtil.notNull(action, "SQL执行动作不能为空");
        String captured = current();
        return () -> {
            String previous = CURRENT.get();
            bind(captured);
            logBind(captured, previous, true);
            try {
                return action.call();
            } finally {
                bind(previous);
                logRestore(captured, previous);
            }
        };
    }

    /**
     * 切换上下文并执行动作，结束后恢复原上下文。
     *
     * @param dataSourceId 归一化后的数据源标识，null 表示默认数据源
     * @param action       执行动作
     * @param forceSwitch  true 时允许切换到默认数据源（清空上下文）
     * @param <T>          返回值类型
     * @return 动作返回值
     */
    private static <T> T switchWith(String dataSourceId, Supplier<T> action, boolean forceSwitch) {
        if (dataSourceId == null && !forceSwitch) {
            return action.get();
        }
        String previous = CURRENT.get();
        bind(dataSourceId);
        logBind(dataSourceId, previous, forceSwitch);
        try {
            return action.get();
        } finally {
            bind(previous);
            logRestore(dataSourceId, previous);
        }
    }

    /**
     * 输出上下文绑定调试日志。
     *
     * @param dataSourceId 本次绑定标识，null 表示默认数据源
     * @param previous     绑定前标识
     * @param explicit     是否显式绑定
     */
    private static void logBind(String dataSourceId, String previous, boolean explicit) {
        log.debug("绑定SQL数据源上下文：dataSourceId={}, previousDataSourceId={}, explicit={}, thread={}",
            dataSourceId == null ? "default" : dataSourceId,
            previous == null ? "default" : previous,
            explicit, Thread.currentThread().getName());
    }

    /**
     * 输出上下文恢复调试日志。
     *
     * @param dataSourceId 本次绑定标识，null 表示默认数据源
     * @param previous     恢复的目标标识
     */
    private static void logRestore(String dataSourceId, String previous) {
        log.debug("恢复SQL数据源上下文：dataSourceId={}, restoredDataSourceId={}, thread={}",
            dataSourceId == null ? "default" : dataSourceId,
            previous == null ? "default" : previous, Thread.currentThread().getName());
    }

    /**
     * 将数据源标识绑定到当前线程，null 时移除绑定。
     *
     * @param dataSourceId 归一化后的数据源标识，可为 null
     */
    private static void bind(String dataSourceId) {
        if (dataSourceId == null) {
            CURRENT.remove();
        } else {
            CURRENT.set(dataSourceId);
        }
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
