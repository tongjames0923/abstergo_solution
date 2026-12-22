package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.annotation.JacksonAnnotationsInside;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;

import java.lang.annotation.*;

/**
 * 类型化载荷字段标记注解（Jackson 适配层）
 * <p>
 * 标注在接口/抽象类型字段、方法或参数上，序列化时写成
 * {@code {"type":"实现类全限定名","payload":{...}}} 信封结构，反序列化时按信封类型还原实现类。
 * 仅作用于被标注的字段，不改变全局 ObjectMapper 的类型信息策略；请勿标注在接口类型自身上，避免序列化递归。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Target({ElementType.FIELD, ElementType.METHOD, ElementType.PARAMETER})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@JacksonAnnotationsInside
@JsonSerialize(using = TypedPayloadSerializer.class)
@JsonDeserialize(using = TypedPayloadDeserializer.class)
public @interface TypedPayload {
}
