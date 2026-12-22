package com.tbs.common.data.envelope.jackson;

import com.fasterxml.jackson.databind.JavaType;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.type.MapType;
import com.tbs.common.data.envelope.IPayloadTypeResolver;
import com.tbs.common.data.envelope.SimplePayloadTypeResolver;
import com.tbs.common.data.envelope.TypedPayloadEnvelope;
import com.tbs.common.data.envelope.TypedPayloadUtils;
import com.tbs.common.util.framework.SpringUtil;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.util.*;

/**
 * 类型化载荷 Jackson 适配支持
 * <p>
 * 集中承载信封节点识别、载荷递归规范化（非 final 集合/Map 元素套信封）、信封/旧普通 JSON 解码与 Map 兜底逻辑。
 * 仅位于 Jackson 适配层，协议核心不依赖本类。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
final class TypedPayloadJacksonSupport {

    /**
     * 默认类型解析器
     */
    private static final IPayloadTypeResolver DEFAULT_RESOLVER = new SimplePayloadTypeResolver();

    private TypedPayloadJacksonSupport() {
    }

    /**
     * 规范化信封载荷内容：对集合/Map 中的非 final 元素递归包装为类型化信封
     *
     * @param value 载荷内容
     * @return 规范化后的载荷内容
     */
    static Object normalizePayload(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof TypedPayloadEnvelope) {
            return value;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>(collection.size());
            for (Object item : collection) {
                result.add(wrapIfNeeded(item));
            }
            return result;
        }
        if (value instanceof Map<?, ?> map) {
            Map<Object, Object> result = new LinkedHashMap<>();
            map.forEach((key, item) -> result.put(key, wrapIfNeeded(item)));
            return result;
        }
        return value;
    }

    /**
     * 集合/Map 元素包装为类型化信封
     * <p>
     * 按非 final 规则或强制白名单（默认 Long）套元素信封；String、数组、排除类型等 final raw 值保持原样。
     * </p>
     *
     * @param value 元素内容
     * @return 包装后的元素
     */
    private static Object wrapIfNeeded(Object value) {
        if (value == null || value instanceof TypedPayloadEnvelope) {
            return value;
        }
        Class<?> valueClass = value.getClass();
        if (valueClass.isArray()) {
            // ponytail: 数组保持原样，不套元素信封；需多态元素时改用集合字段
            return value;
        }
        var policy = TypedPayloadUtils.getPolicy();
        if (!policy.shouldEnvelope(valueClass) && !policy.isForcedType(valueClass)) {
            return value;
        }
        return new TypedPayloadEnvelope(valueClass.getName(), normalizePayload(value));
    }

    /**
     * 判断节点是否为类型化载荷信封结构
     *
     * @param node JSON 节点
     * @return 信封结构返回 {@code true}
     */
    static boolean isEnvelopeNode(JsonNode node) {
        return node != null && node.isObject() && node.size() == 2 && node.has(TypedPayloadEnvelope.TYPE_KEY)
            && node.get(TypedPayloadEnvelope.TYPE_KEY).isTextual()
            && node.has(TypedPayloadEnvelope.PAYLOAD_KEY);
    }

    /**
     * 解码节点为期望类型对象（信封优先、旧普通 JSON 兼容、失败 Map 兜底）
     *
     * @param node         JSON 节点
     * @param expectedType 期望类型，可为空（按 Object 处理）
     * @param mapper       当前 ObjectMapper
     * @return 解码结果，无法还原且无法兜底时返回 {@code null}
     */
    static Object decode(JsonNode node, JavaType expectedType, ObjectMapper mapper) {
        if (node == null || node.isNull()) {
            return null;
        }
        JavaType effectiveType = expectedType == null ? mapper.constructType(Object.class) : expectedType;
        if (isEnvelopeNode(node)) {
            return decodeEnvelopeNode(node, effectiveType, mapper);
        }
        return decodePlainNode(node, effectiveType, mapper);
    }

    /**
     * 解码类型化信封节点
     *
     * @param node         信封节点
     * @param expectedType 期望类型（含泛型）
     * @param mapper       ObjectMapper
     * @return 解码结果
     */
    private static Object decodeEnvelopeNode(JsonNode node, JavaType expectedType, ObjectMapper mapper) {
        String typeName = node.get(TypedPayloadEnvelope.TYPE_KEY).asText();
        JsonNode payloadNode = node.get(TypedPayloadEnvelope.PAYLOAD_KEY);
        Class<?> expectedRaw = expectedType.getRawClass();
        Class<?> implClass = resolveType(typeName);
        if (implClass != null && isConcreteClass(implClass) && expectedRaw.isAssignableFrom(implClass)) {
            try {
                Object result = decodePayloadNode(payloadNode, implClass, expectedType, mapper);
                if (result != null) {
                    return result;
                }
            } catch (Exception e) {
                log.debug("类型化信封载荷绑定失败，尝试兜底: type={}, expectedType={}", typeName, expectedRaw.getName(), e);
            }
        }
        return fallbackNode(node, payloadNode, expectedType, mapper);
    }

    /**
     * 解码旧普通 JSON 节点（无信封兼容路径）
     *
     * @param node         节点
     * @param expectedType 期望类型
     * @param mapper       ObjectMapper
     * @return 解码结果
     */
    private static Object decodePlainNode(JsonNode node, JavaType expectedType, ObjectMapper mapper) {
        Class<?> raw = expectedType.getRawClass();
        try {
            return mapper.treeToValue(node, expectedType);
        } catch (Exception e) {
            log.debug("旧普通 JSON 直接绑定失败，尝试 Map 兜底: expectedType={}", raw.getName(), e);
            Object fallback = toFallbackValue(node);
            if (fallback != null && raw.isInstance(fallback)) {
                return fallback;
            }
            if (fallback != null) {
                try {
                    return mapper.convertValue(fallback, expectedType);
                } catch (Exception convertError) {
                    log.debug("旧普通 JSON Map 兜底转换失败: expectedType={}", raw.getName(), convertError);
                }
            }
            // ponytail: 旧无信封抽象类型只能降级 Map；字段声明类型装不下 Map 时返回 null，读取侧需改用 parseObjectOrMap
            log.warn("旧普通 JSON 数据无法绑定目标类型且无法 Map 兜底，返回 null: expectedType={}", raw.getName());
            return null;
        }
    }

    /**
     * 按信封声明的实现类解码载荷节点
     *
     * @param payloadNode   载荷节点
     * @param implClass     实现类
     * @param expectedType  期望类型（含泛型）
     * @param mapper        ObjectMapper
     * @return 解码结果
     * @throws Exception 绑定失败
     */
    private static Object decodePayloadNode(JsonNode payloadNode, Class<?> implClass, JavaType expectedType,
        ObjectMapper mapper) throws Exception {
        if (payloadNode == null || payloadNode.isNull()) {
            return null;
        }
        if (Collection.class.isAssignableFrom(implClass)) {
            if (!payloadNode.isArray()) {
                return null;
            }
            JavaType contentType = contentType(expectedType, mapper);
            Collection<Object> collection = newCollection(implClass);
            for (JsonNode elementNode : payloadNode) {
                collection.add(decodeElementNode(elementNode, contentType, mapper));
            }
            return collection;
        }
        if (Map.class.isAssignableFrom(implClass)) {
            if (!payloadNode.isObject()) {
                return null;
            }
            JavaType valueType = expectedType instanceof MapType mapType ? mapType.getContentType()
                : expectedType.getContentType();
            JavaType keyType = expectedType instanceof MapType keyMapType ? keyMapType.getKeyType()
                : expectedType.getKeyType();
            Map<Object, Object> map = newMap(implClass);
            Iterator<Map.Entry<String, JsonNode>> fields = payloadNode.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                Object key = convertMapKey(entry.getKey(), keyType, mapper);
                map.put(key, decodeElementNode(entry.getValue(), valueType, mapper));
            }
            return map;
        }
        if (implClass.isArray()) {
            if (!payloadNode.isArray()) {
                return null;
            }
            Class<?> componentType = implClass.getComponentType();
            JavaType componentJavaType = mapper.constructType(componentType);
            Object array = Array.newInstance(componentType, payloadNode.size());
            for (int i = 0; i < payloadNode.size(); i++) {
                Array.set(array, i, decodeElementNode(payloadNode.get(i), componentJavaType, mapper));
            }
            return array;
        }
        return mapper.treeToValue(payloadNode, implClass);
    }

    /**
     * 解码集合/Map 元素节点（信封递归、旧普通数据兼容、失败 Map 兜底）
     *
     * @param elementNode 元素节点
     * @param elementType 元素声明类型
     * @param mapper      ObjectMapper
     * @return 元素解码结果
     */
    private static Object decodeElementNode(JsonNode elementNode, JavaType elementType, ObjectMapper mapper) {
        if (elementNode == null || elementNode.isNull()) {
            return null;
        }
        JavaType effectiveType = elementType == null ? mapper.constructType(Object.class) : elementType;
        if (isEnvelopeNode(elementNode)) {
            return decodeEnvelopeNode(elementNode, effectiveType, mapper);
        }
        try {
            return mapper.treeToValue(elementNode, effectiveType);
        } catch (Exception e) {
            log.debug("集合元素直接绑定失败，尝试自然值/Map 兜底: elementType={}", effectiveType.getRawClass().getName(), e);
            Object fallback = toFallbackValue(elementNode);
            if (fallback != null && effectiveType.getRawClass().isInstance(fallback)) {
                return fallback;
            }
            return fallback;
        }
    }

    /**
     * 信封无法还原类型时执行兜底链
     *
     * @param envelopeNode 原始信封节点
     * @param payloadNode  载荷节点
     * @param expectedType 期望类型
     * @param mapper       ObjectMapper
     * @return 兜底结果
     */
    private static Object fallbackNode(JsonNode envelopeNode, JsonNode payloadNode, JavaType expectedType,
        ObjectMapper mapper) {
        JsonNode source = payloadNode == null ? envelopeNode : payloadNode;
        Object fallback = toFallbackValue(source);
        Class<?> raw = expectedType.getRawClass();
        if (fallback != null && raw.isInstance(fallback)) {
            return fallback;
        }
        if (fallback != null) {
            try {
                return mapper.convertValue(fallback, expectedType);
            } catch (Exception e) {
                log.debug("类型化信封 Map 兜底转换失败: expectedType={}", raw.getName(), e);
            }
        }
        if (raw == Object.class) {
            return fallback;
        }
        log.warn("类型化信封无法还原且无法 Map 兜底，返回 null: expectedType={}", raw.getName());
        return null;
    }

    /**
     * 将 JSON 节点递归转为纯 Map/List/标量数据（剥除嵌套信封外壳）
     *
     * @param node JSON 节点
     * @return 兜底数据
     */
    private static Object toFallbackValue(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        if (isEnvelopeNode(node)) {
            return toFallbackValue(node.get(TypedPayloadEnvelope.PAYLOAD_KEY));
        }
        if (node.isObject()) {
            Map<String, Object> map = new LinkedHashMap<>();
            Iterator<Map.Entry<String, JsonNode>> fields = node.fields();
            while (fields.hasNext()) {
                Map.Entry<String, JsonNode> entry = fields.next();
                map.put(entry.getKey(), toFallbackValue(entry.getValue()));
            }
            return map;
        }
        if (node.isArray()) {
            List<Object> list = new ArrayList<>(node.size());
            for (JsonNode item : node) {
                list.add(toFallbackValue(item));
            }
            return list;
        }
        if (node.isTextual()) {
            return node.asText();
        }
        if (node.isBoolean()) {
            return node.booleanValue();
        }
        if (node.isNumber()) {
            return node.numberValue();
        }
        return null;
    }

    /**
     * 解析集合内容类型
     *
     * @param expectedType 期望类型
     * @param mapper       ObjectMapper
     * @return 内容类型，缺省为 Object
     */
    private static JavaType contentType(JavaType expectedType, ObjectMapper mapper) {
        JavaType contentType = expectedType.getContentType();
        return contentType == null ? mapper.constructType(Object.class) : contentType;
    }

    /**
     * 转换 Map 键
     *
     * @param rawKey  JSON 键名
     * @param keyType 目标键类型
     * @param mapper  ObjectMapper
     * @return 转换后的键
     */
    private static Object convertMapKey(String rawKey, JavaType keyType, ObjectMapper mapper) {
        if (keyType == null || keyType.getRawClass() == String.class || keyType.getRawClass() == Object.class) {
            return rawKey;
        }
        try {
            return mapper.convertValue(rawKey, keyType);
        } catch (Exception e) {
            return rawKey;
        }
    }

    /**
     * 解析类型标识
     *
     * @param typeName 类型标识
     * @return 实现类，无法解析返回 null
     */
    private static Class<?> resolveType(String typeName) {
        try {
            IPayloadTypeResolver resolver = SpringUtil.getBean(IPayloadTypeResolver.class);
            if (resolver != null) {
                return resolver.resolve(typeName);
            }
        } catch (Exception ignored) {
            // fallback
        }
        return DEFAULT_RESOLVER.resolve(typeName);
    }

    /**
     * 判断类型是否为可实例化具体类
     *
     * @param clazz 类型
     * @return 具体类返回 true
     */
    private static boolean isConcreteClass(Class<?> clazz) {
        return !clazz.isInterface() && !Modifier.isAbstract(clazz.getModifiers()) && !clazz.isPrimitive()
            && !clazz.isArray();
    }

    /**
     * 创建目标集合实例
     *
     * @param implClass 集合实现类
     * @return 集合实例
     */
    @SuppressWarnings("unchecked")
    private static Collection<Object> newCollection(Class<?> implClass) {
        try {
            Constructor<?> constructor = implClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (Collection<Object>)constructor.newInstance();
        } catch (Exception e) {
            if (Set.class.isAssignableFrom(implClass)) {
                return new LinkedHashSet<>();
            }
            return new ArrayList<>();
        }
    }

    /**
     * 创建目标 Map 实例
     *
     * @param implClass Map 实现类
     * @return Map 实例
     */
    @SuppressWarnings("unchecked")
    private static Map<Object, Object> newMap(Class<?> implClass) {
        try {
            Constructor<?> constructor = implClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            return (Map<Object, Object>)constructor.newInstance();
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
