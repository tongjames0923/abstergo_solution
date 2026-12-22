package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.tbs.common.data.envelope.ITypedPayloadFormat;
import com.tbs.common.data.envelope.TypedPayloadEnvelope;
import com.tbs.common.util.base.JsonUtils;
import com.tbs.common.util.base.StrUtil;
import lombok.extern.slf4j.Slf4j;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 类型化载荷 Jackson 序列化适配实现
 * <p>
 * 基于独立内部序列化 profile 的 ObjectMapper 实现 {@link ITypedPayloadFormat}：
 * 以容器统一 ObjectMapper 副本为基线并挂载 {@link TypedPayloadAutoModule}，与 Spring MVC/HTTP 契约 mapper 隔离，
 * 因此前端返回契约（如 AjaxResult）不受自动信封影响。若主序列化能力更换，替换本适配实现即可。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public class JacksonTypedPayloadFormat implements ITypedPayloadFormat {

    /**
     * 内部类型化序列化 profile 的 ObjectMapper
     */
    private final ObjectMapper mapper;

    /**
     * 构建适配实现，内部创建独立序列化 profile mapper
     */
    public JacksonTypedPayloadFormat() {
        this(createTypedMapper());
    }

    /**
     * 构建适配实现
     *
     * @param mapper 内部类型化序列化 profile 的 ObjectMapper
     */
    JacksonTypedPayloadFormat(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * 创建内部类型化序列化 profile 的 ObjectMapper
     *
     * @return 独立 ObjectMapper
     */
    private static ObjectMapper createTypedMapper() {
        ObjectMapper base = null;
        try {
            base = JsonUtils.getMapperInstance();
        } catch (Exception e) {
            log.debug("未获取到统一 ObjectMapper，使用离线兜底 mapper 创建类型化序列化 profile");
        }
        ObjectMapper typed = base == null ? JsonUtils.createMapper() : base.copy();
        typed.registerModule(new TypedPayloadAutoModule());
        return typed;
    }

    /**
     * 序列化类型化信封为字节
     *
     * @param envelope 类型化信封
     * @return 字节数组，失败返回 null
     */
    @Override
    public byte[] serializeEnvelope(TypedPayloadEnvelope envelope) {
        if (envelope == null) {
            return null;
        }
        try {
            return mapper.writeValueAsBytes(envelope);
        } catch (JsonProcessingException e) {
            log.error("类型化载荷信封序列化失败: type={}", envelope.getType(), e);
            return null;
        }
    }

    /**
     * 序列化类型化信封为字符串
     *
     * @param envelope 类型化信封
     * @return 字符串，失败返回 null
     */
    @Override
    public String serializeEnvelopeToString(TypedPayloadEnvelope envelope) {
        if (envelope == null) {
            return null;
        }
        try {
            return mapper.writeValueAsString(envelope);
        } catch (JsonProcessingException e) {
            log.error("类型化载荷信封序列化失败: type={}", envelope.getType(), e);
            return null;
        }
    }

    /**
     * 不套外层信封直接序列化
     *
     * @param value 普通对象
     * @return 字节数组，失败返回 null
     */
    @Override
    public byte[] serializePlain(Object value) {
        if (value == null) {
            return null;
        }
        try {
            return mapper.writeValueAsBytes(value);
        } catch (JsonProcessingException e) {
            log.error("普通载荷序列化失败: type={}", value.getClass().getName(), e);
            return null;
        }
    }

    /**
     * 解析信封结构
     *
     * @param data 序列化字节
     * @return 信封对象，非信封或失败返回 null
     */
    @Override
    public TypedPayloadEnvelope decodeEnvelope(byte[] data) {
        return data == null || data.length == 0 ? null
            : decodeEnvelope(new String(data, StandardCharsets.UTF_8));
    }

    /**
     * 解析信封结构
     *
     * @param data 序列化字符串
     * @return 信封对象，非信封或失败返回 null
     */
    @Override
    public TypedPayloadEnvelope decodeEnvelope(String data) {
        if (StrUtil.isEmpty(data)) {
            return null;
        }
        try {
            return toEnvelope(mapper.readTree(data));
        } catch (Exception e) {
            log.debug("类型化信封解析失败，按非信封数据处理", e);
            return null;
        }
    }

    /**
     * 将 JSON 节点转为信封对象
     *
     * @param node JSON 节点
     * @return 信封对象，非信封返回 null
     * @throws JsonProcessingException 载荷解析失败
     */
    private TypedPayloadEnvelope toEnvelope(JsonNode node) throws JsonProcessingException {
        if (!TypedPayloadJacksonSupport.isEnvelopeNode(node)) {
            return null;
        }
        String type = node.get(TypedPayloadEnvelope.TYPE_KEY).asText();
        JsonNode payloadNode = node.get(TypedPayloadEnvelope.PAYLOAD_KEY);
        Object payload = payloadNode == null || payloadNode.isNull() ? null
            : mapper.treeToValue(payloadNode, Object.class);
        return new TypedPayloadEnvelope(type, payload);
    }

    /**
     * 将信封载荷绑定额定类型
     *
     * @param payload     载荷内容
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 绑定结果
     */
    @Override
    public <T> T convertPayload(Object payload, Class<T> targetClass) {
        return mapper.convertValue(payload, targetClass);
    }

    /**
     * 按目标类型直接解析旧普通序列化数据
     *
     * @param data        普通字节
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 目标对象，失败返回 null
     */
    @Override
    public <T> T parsePlain(byte[] data, Class<T> targetClass) {
        return data == null || data.length == 0 ? null
            : parsePlain(new String(data, StandardCharsets.UTF_8), targetClass);
    }

    /**
     * 按目标类型直接解析旧普通 JSON
     *
     * @param data        普通字符串
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 目标对象，失败返回 null
     */
    @Override
    public <T> T parsePlain(String data, Class<T> targetClass) {
        if (StrUtil.isEmpty(data) || targetClass == null) {
            return null;
        }
        try {
            return mapper.readValue(data, targetClass);
        } catch (Exception e) {
            log.debug("旧普通数据解析失败: targetClass={}", targetClass.getName(), e);
            return null;
        }
    }

    /**
     * 按旧普通数据解析为 Map
     *
     * @param data 普通字节
     * @return Map 数据，失败返回 null
     */
    @Override
    public Map<String, Object> parsePlainMap(byte[] data) {
        return data == null || data.length == 0 ? null
            : parsePlainMap(new String(data, StandardCharsets.UTF_8));
    }

    /**
     * 按旧普通 JSON 解析为 Map
     *
     * @param data 普通字符串
     * @return Map 数据，失败返回 null
     */
    @Override
    public Map<String, Object> parsePlainMap(String data) {
        if (StrUtil.isEmpty(data)) {
            return null;
        }
        try {
            return mapper.readValue(data, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception e) {
            log.debug("旧普通数据解析为 Map 失败", e);
            return null;
        }
    }
}
