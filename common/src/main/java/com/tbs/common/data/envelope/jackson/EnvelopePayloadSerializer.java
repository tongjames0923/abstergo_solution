package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;

import java.io.IOException;

/**
 * 信封载荷字段序列化器
 * <p>
 * 仅用于 {@link com.tbs.common.data.envelope.TypedPayloadEnvelope#PAYLOAD_KEY} 字段：
 * 不再对信封载荷本身套外层信封，仅对其中的集合/Map 元素递归套信封，POJO 字段由自动信封模块处理。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class EnvelopePayloadSerializer extends JsonSerializer<Object> {

    /**
     * 序列化信封载荷内容
     *
     * @param value       载荷内容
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
        gen.writeObject(TypedPayloadJacksonSupport.normalizePayload(value));
    }
}
