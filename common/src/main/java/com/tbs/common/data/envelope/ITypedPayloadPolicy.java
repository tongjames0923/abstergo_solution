package com.tbs.common.data.envelope;

/**
 * 类型化载荷信封策略
 * <p>
 * 决定内部类型化序列化 profile 是否对指定类型自动套用 {@link TypedPayloadEnvelope} 信封，
 * 以及哪些类型需要排除（如前端契约类型、协议帧等）或强制转换（如被全局 Jackson 定制改写的 Long）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface ITypedPayloadPolicy {

    /**
     * 判断类型是否需要自动套用类型化载荷信封
     *
     * @param type 字段声明类型或运行时类型
     * @return 需要套信封返回 {@code true}
     */
    boolean shouldEnvelope(Class<?> type);

    /**
     * 判断类型是否被排除出自动信封处理
     *
     * @param type 待判断类型
     * @return 被排除返回 {@code true}
     */
    boolean isExcludedType(Class<?> type);

    /**
     * 判断类型是否在强制信封白名单中
     *
     * @param type 待判断类型
     * @return 强制套信封返回 {@code true}
     */
    default boolean isForcedType(Class<?> type) {
        return false;
    }
}
