package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.*;
import com.fasterxml.jackson.databind.deser.ContextualDeserializer;
import com.tbs.common.util.base.JsonUtils;

import java.io.IOException;

/**
 * 类型化载荷反序列化器（Jackson 适配层）
 * <p>
 * 读取类型化信封结构并按字段声明类型（含泛型信息）还原实现类；同时兼容旧普通 JSON 数据：
 * 类型不可用/绑定失败时按声明类型能力回退 Map（目标类型可承载时），否则回退声明类型直接绑定或返回 null。
 * 本类属于 Jackson 适配层，协议核心不依赖 Jackson。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadDeserializer extends JsonDeserializer<Object> implements ContextualDeserializer {

    /**
     * 字段声明的目标类型（含泛型信息）
     */
    private final JavaType expectedType;

    /**
     * 默认构造，供 Jackson 实例化后经 {@link #createContextual} 绑定实际字段类型
     */
    public TypedPayloadDeserializer() {
        this((JavaType)null);
    }

    /**
     * 构建绑定目标类型的反序列化器
     *
     * @param expectedType 字段声明的目标类型
     */
    public TypedPayloadDeserializer(JavaType expectedType) {
        this.expectedType = expectedType;
    }

    /**
     * 按字段声明类型创建上下文反序列化器
     *
     * @param ctxt     反序列化上下文
     * @param property 目标属性，可能为空
     * @return 绑定目标类型的反序列化器
     */
    @Override
    public JsonDeserializer<?> createContextual(DeserializationContext ctxt, BeanProperty property) {
        JavaType contextualType = ctxt.getContextualType();
        if (contextualType == null && property != null) {
            contextualType = property.getType();
        }
        return new TypedPayloadDeserializer(contextualType);
    }

    /**
     * 从类型化信封或旧普通 JSON 还原目标对象
     *
     * @param p    JSON 解析器
     * @param ctxt 反序列化上下文
     * @return 还原后的目标对象，JSON null 返回 {@code null}
     * @throws IOException 读取失败
     */
    @Override
    public Object deserialize(JsonParser p, DeserializationContext ctxt) throws IOException {
        if (p.currentToken() == JsonToken.VALUE_NULL) {
            return null;
        }
        JsonNode node = p.readValueAsTree();
        ObjectMapper mapper = p.getCodec() instanceof ObjectMapper objectMapper ? objectMapper
            : JsonUtils.getMapperInstance();
        return TypedPayloadJacksonSupport.decode(node, expectedType, mapper);
    }
}
