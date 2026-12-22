package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.tbs.common.data.envelope.TypedPayloadEnvelope;

import java.io.IOException;

/**
 * 类型化载荷序列化器
 * <p>
 * 将字段值写成 {@code {"type":"实现类全限定名","payload":{...}}} 信封结构；
 * 载荷内的集合/Map 元素按策略递归套用信封，POJO 字段由自动信封模块递归处理。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadSerializer extends JsonSerializer<Object> {

    /**
     * 序列化字段值为类型化载荷信封
     *
     * @param value       字段值
     * @param gen         JSON 生成器
     * @param serializers 序列化上下文
     * @throws IOException 写入失败
     */
    @Override
    public void serialize(Object value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
        if (value == null) {
            gen.writeNull();
            return;
        }
        gen.writeStartObject();
        gen.writeStringField(TypedPayloadEnvelope.TYPE_KEY, value.getClass().getName());
        gen.writeFieldName(TypedPayloadEnvelope.PAYLOAD_KEY);
        gen.writeObject(TypedPayloadJacksonSupport.normalizePayload(value));
        gen.writeEndObject();
    }
}
