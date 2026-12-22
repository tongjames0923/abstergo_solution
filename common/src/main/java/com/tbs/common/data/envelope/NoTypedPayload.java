package com.tbs.common.data.envelope;

import java.lang.annotation.*;

/**
 * 禁止自动类型化载荷信封标记注解
 * <p>
 * 标注在类型或字段上，表示内部类型化序列化 profile 不对其自动套用 {@link TypedPayloadEnvelope} 信封：
 * 类型级排除作用于该类型自身的属性序列化/反序列化，字段级排除仅作用于该字段。
 * 与具体 JSON 实现无关，供 {@link ITypedPayloadPolicy} 与各序列化适配层统一识别。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Target({ElementType.TYPE, ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface NoTypedPayload {
}
