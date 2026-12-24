package com.tbs.common.data.envelope;

import com.tbs.common.constant.CommonI18nConstant;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.SpringUtil;
import lombok.extern.slf4j.Slf4j;

import java.lang.reflect.Constructor;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * 类型化载荷统一工具类
 * <p>
 * 项目统一的多态载荷序列化能力：线格式为 {@code {"type":"实现类全限定名","payload":{...}}}，
 * 不启用全局 Jackson default typing，不依赖具体序列化实现（通过 {@link ITypedPayloadFormat} SPI 适配）。
 * 严格模式（{@code parseObject}）校验失败按系统错误断言抛出；
 * 宽松模式（{@code parseObjectOrMap}/{@code parseListOrMap}）无法还原目标类型时将数据写入调用方传入的 Map/List 容器，主返回 {@code null}；
 * 同时兼容旧普通 JSON 数据（无信封）读取与 Map 兜底。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public final class TypedPayloadUtils {

    /**
     * 默认类型解析器，容器中无 {@link IPayloadTypeResolver} Bean 时使用
     */
    private static final IPayloadTypeResolver DEFAULT_TYPE_RESOLVER = new SimplePayloadTypeResolver();

    /**
     * 默认类型化载荷信封策略
     */
    private static final ITypedPayloadPolicy DEFAULT_POLICY = new SimpleTypedPayloadPolicy();

    /**
     * 缓存的序列化适配实现
     */
    private static volatile ITypedPayloadFormat cachedFormat;

    /**
     * 容器中解析到的类型化载荷信封策略
     */
    private static volatile ITypedPayloadPolicy springPolicy;

    private TypedPayloadUtils() {
    }

    /**
     * 将载荷包装为类型化信封
     *
     * @param payload 载荷对象，可为空
     * @return 类型化信封，载荷为空时返回 {@code null}
     */
    public static TypedPayloadEnvelope encode(Object payload) {
        if (payload == null) {
            return null;
        }
        return new TypedPayloadEnvelope(payload.getClass().getName(), payload);
    }

    /**
     * 将载荷编码为类型化信封字节
     *
     * @param payload 载荷对象，可为空
     * @return 序列化字节，载荷为空或编码失败返回 {@code null}
     */
    public static byte[] toJSONBytes(Object payload) {
        if (payload == null) {
            return null;
        }
        return requireFormat().serializeEnvelope(encode(payload));
    }

    /**
     * 将载荷编码为类型化信封字符串
     *
     * @param payload 载荷对象，可为空
     * @return 序列化字符串，载荷为空或编码失败返回 {@code null}
     */
    public static String toJSONString(Object payload) {
        if (payload == null) {
            return null;
        }
        return requireFormat().serializeEnvelopeToString(encode(payload));
    }

    /**
     * 统一序列化入口（内部类型化序列化 profile，第三方推荐调用）
     * <p>
     * 与默认 {@code jsonTransformer}、Redis 值序列化器、MQ 负载序列化共用同一套策略：
     * 非 final 对象或强制白名单类型（默认 Long）写为类型化信封，String 等基础 final 值保持普通 JSON。
     * </p>
     *
     * @param value 待序列化对象，可为空
     * @return 序列化字节，值为空或失败返回 {@code null}
     */
    public static byte[] serialize(Object value) {
        if (value == null) {
            return null;
        }
        ITypedPayloadFormat format = requireFormat();
        Class<?> valueClass = value.getClass();
        ITypedPayloadPolicy policy = getPolicy();
        if (policy.isExcludedType(valueClass)) {
            return format.serializePlain(value);
        }
        if (value instanceof Collection<?> || value instanceof Map<?, ?>) {
            String containerType =
                value instanceof Map<?, ?> ? LinkedHashMap.class.getName() : ArrayList.class.getName();
            return format.serializeEnvelope(new TypedPayloadEnvelope(containerType, normalizePayload(value)));
        }
        if (policy.shouldEnvelope(valueClass) || policy.isForcedType(valueClass)) {
            return format.serializeEnvelope(encode(value));
        }
        return format.serializePlain(value);
    }

    /**
     * 规范化信封载荷内容：对集合/Map 中的非 final 元素递归包装为类型化信封
     * <p>
     * 顶层集合/Map 自身使用稳定容器类型声明信封，元素按策略递归套信封，
     * 避免无目标类型读取（如 Redis 缓存反序列化）时集合元素退化为 {@link LinkedHashMap}。
     * </p>
     *
     * @param value 载荷内容，可为空
     * @return 规范化后的载荷内容
     */
    public static Object normalizePayload(Object value) {
        if (value == null || value instanceof TypedPayloadEnvelope) {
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
     * 按策略包装单个集合/Map 元素
     *
     * @param value 元素内容，可为空
     * @return 需要类型信息时返回类型化信封，否则返回原值
     */
    private static Object wrapIfNeeded(Object value) {
        if (value == null || value instanceof TypedPayloadEnvelope) {
            return value;
        }
        Class<?> valueClass = value.getClass();
        if (valueClass.isArray()) {
            return value;
        }
        ITypedPayloadPolicy policy = getPolicy();
        if (!policy.shouldEnvelope(valueClass) && !policy.isForcedType(valueClass)) {
            return value;
        }
        return new TypedPayloadEnvelope(valueClass.getName(), normalizePayload(value));
    }

    /**
     * 统一序列化入口（字符串形态）
     *
     * @param value 待序列化对象，可为空
     * @return UTF-8 JSON 字符串，值为空或失败返回 {@code null}
     */
    public static String serializeToString(Object value) {
        byte[] bytes = serialize(value);
        return bytes == null ? null : new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * 严格模式：从类型化信封还原目标类型对象
     *
     * @param envelope     类型化信封
     * @param expectedType 期望的目标类型（接口/抽象类/父类）
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象
     */
    public static <T> T parseObject(TypedPayloadEnvelope envelope, Class<T> expectedType) {
        AssertUtil.isTrueSystemError(envelope == null)
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_REQUIRED).throwIt();
        AssertUtil.isTrueSystemError(expectedType == null)
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_EXPECTED_TYPE_REQUIRED).throwIt();
        String typeName = envelope.getType();
        AssertUtil.isTrueSystemError(StrUtil.isEmpty(typeName))
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_TYPE_REQUIRED).throwIt();
        Class<?> implClass = resolveTypeResolver().resolve(typeName);
        AssertUtil.isTrueSystemError(implClass == null || !isConcreteClass(implClass)
                || !expectedType.isAssignableFrom(implClass))
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_TYPE_INVALID).params(typeName).throwIt();
        Object payload = envelope.getPayload();
        AssertUtil.isTrueSystemError(payload == null)
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_PAYLOAD_REQUIRED).throwIt();
        try {
            Object result = decodeEnvelopePayload(expectedType, implClass, payload);
            AssertUtil.isTrueSystemError(result == null)
                .i18n(CommonI18nConstant.TYPED_PAYLOAD_PARSE_FAILED).throwIt();
            return expectedType.cast(result);
        } catch (FormattedRuntimeException e) {
            throw e;
        } catch (Exception e) {
            AssertUtil.isTrueSystemError(true)
                .i18n(CommonI18nConstant.TYPED_PAYLOAD_PARSE_FAILED).cause(e).throwIt();
            return null;
        }
    }

    /**
     * 严格模式：从类型化信封字节还原目标类型对象，兼容旧普通 JSON 数据
     *
     * @param bytes        序列化字节（信封或旧普通 JSON）
     * @param expectedType 期望的目标类型
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象
     */
    public static <T> T parseObject(byte[] bytes, Class<T> expectedType) {
        AssertUtil.isTrueSystemError(bytes == null || bytes.length == 0)
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_PARSE_FAILED).throwIt();
        return parseObject(new String(bytes, StandardCharsets.UTF_8), expectedType);
    }

    /**
     * 严格模式：从 JSON 字符串还原目标类型对象，兼容旧普通 JSON 数据
     *
     * @param json         JSON 字符串（信封或旧普通 JSON）
     * @param expectedType 期望的目标类型
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象
     */
    public static <T> T parseObject(String json, Class<T> expectedType) {
        AssertUtil.isTrueSystemError(StrUtil.isEmpty(json))
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_PARSE_FAILED).throwIt();
        AssertUtil.isTrueSystemError(expectedType == null)
            .i18n(CommonI18nConstant.TYPED_PAYLOAD_EXPECTED_TYPE_REQUIRED).throwIt();
        ITypedPayloadFormat format = requireFormat();
        TypedPayloadEnvelope envelope = format.decodeEnvelope(json);
        if (envelope != null) {
            return parseObject(envelope, expectedType);
        }
        T plain = format.parsePlain(json, expectedType);
        if (plain != null) {
            return plain;
        }
        return assertMapFallback(format.parsePlainMap(json), expectedType);
    }

    /**
     * 统一反序列化入口（内部类型化序列化 profile，第三方推荐调用）
     * <p>
     * 信封优先按目标类型严格还原；无法还原时若目标类型可承载 Map 则回退 Map，再尝试旧普通 JSON 解析；
     * 全部失败返回 {@code null}，不抛业务断言异常。
     * </p>
     *
     * @param bytes 序列化字节
     * @return 还原后的对象，无法还原返回 {@code null}
     */
    public static Object deserialize(byte[] bytes) {
        return deserialize(bytes, Object.class);
    }

    /**
     * 统一反序列化入口（内部类型化序列化 profile，第三方推荐调用）
     *
     * @param bytes        序列化字节
     * @param expectedType 期望的目标类型
     * @param <T>          目标类型泛型
     * @return 还原后的对象，无法还原返回 {@code null}
     */
    @SuppressWarnings("unchecked")
    public static <T> T deserialize(byte[] bytes, Class<T> expectedType) {
        if (bytes == null || bytes.length == 0 || expectedType == null) {
            return null;
        }
        ITypedPayloadFormat format = requireFormat();
        try {
            TypedPayloadEnvelope envelope = format.decodeEnvelope(bytes);
            if (envelope != null) {
                try {
                    return parseObject(envelope, expectedType);
                } catch (Exception e) {
                    log.debug("类型化信封还原失败，尝试 Map 兜底: type={}, target={}", envelope.getType(),
                        expectedType.getName(), e);
                    return fallbackMap(format, bytes, expectedType);
                }
            }
            T plain = format.parsePlain(bytes, expectedType);
            if (plain != null) {
                return plain;
            }
            Map<String, Object> plainMap = format.parsePlainMap(bytes);
            if (plainMap != null && expectedType.isAssignableFrom(LinkedHashMap.class)) {
                return (T)plainMap;
            }
            return null;
        } catch (Exception e) {
            log.debug("类型化载荷反序列化失败: target={}", expectedType.getName(), e);
            return null;
        }
    }

    /**
     * 反序列化失败时尝试将载荷降级为 Map 或按目标类型转换
     *
     * @param format       序列化适配实现
     * @param bytes        序列化字节
     * @param expectedType 期望类型
     * @param <T>          目标类型泛型
     * @return 兜底结果，无法兜底返回 {@code null}
     */
    private static <T> T fallbackMap(ITypedPayloadFormat format, byte[] bytes, Class<T> expectedType) {
        if (!expectedType.isAssignableFrom(LinkedHashMap.class)) {
            return null;
        }
        Map<String, Object> fallback = new LinkedHashMap<>();
        parseObjectOrMap(bytes, expectedType, fallback);
        if (fallback.isEmpty()) {
            return null;
        }
        try {
            Object result = format.convertPayload(fallback, expectedType);
            if (result != null) {
                return expectedType.cast(result);
            }
        } catch (Exception convertError) {
            log.debug("类型化信封 Map 兜底转换失败: target={}", expectedType.getName(), convertError);
        }
        return expectedType.isInstance(fallback) ? expectedType.cast(fallback) : null;
    }

    /**
     * 统一反序列化入口（JSON 字符串形态）
     *
     * @param json JSON 字符串
     * @return 还原后的对象，无法还原返回 {@code null}
     */
    public static Object deserialize(String json) {
        return deserialize(json == null ? null : json.getBytes(StandardCharsets.UTF_8), Object.class);
    }

    /**
     * 统一反序列化入口（JSON 字符串形态）
     *
     * @param json         JSON 字符串
     * @param expectedType 期望的目标类型
     * @param <T>          目标类型泛型
     * @return 还原后的对象，无法还原返回 {@code null}
     */
    public static <T> T deserialize(String json, Class<T> expectedType) {
        return deserialize(json == null ? null : json.getBytes(StandardCharsets.UTF_8), expectedType);
    }

    /**
     * 统一反序列化入口（宽松模式，与 {@link #parseObjectOrMap} 等价）
     *
     * @param bytes        序列化字节
     * @param expectedType 期望的目标类型
     * @param dataMap      降级数据承载容器，可为空
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象；降级时返回 {@code null}
     */
    public static <T> T deserializeOrMap(byte[] bytes, Class<T> expectedType, Map<String, Object> dataMap) {
        return parseObjectOrMap(bytes, expectedType, dataMap);
    }

    /**
     * 统一反序列化入口（宽松模式，与 {@link #parseObjectOrMap} 等价）
     *
     * @param json         JSON 字符串
     * @param expectedType 期望的目标类型
     * @param dataMap      降级数据承载容器，可为空
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象；降级时返回 {@code null}
     */
    public static <T> T deserializeOrMap(String json, Class<T> expectedType, Map<String, Object> dataMap) {
        return parseObjectOrMap(json, expectedType, dataMap);
    }

    /**
     * 宽松模式（推荐）：从字节读取数据，无法还原目标类型时自动降级写入 Map
     *
     * @param bytes   序列化字节（信封或旧普通 JSON）
     * @param dataMap 降级数据承载容器，可为空；仅降级时写入，不主动清空已有内容
     * @param <T>     目标类型泛型，降级时返回 {@code null}
     * @return 还原后的目标对象；降级或无可解析数据时返回 {@code null}
     */
    public static <T> T parseObjectOrMap(byte[] bytes, Map<String, Object> dataMap) {
        return parseObjectOrMap(bytes, null, dataMap);
    }

    /**
     * 宽松模式（推荐）：从 JSON 字符串读取数据，无法还原目标类型时自动降级写入 Map
     *
     * @param json    JSON 字符串（信封或旧普通 JSON）
     * @param dataMap 降级数据承载容器，可为空；仅降级时写入，不主动清空已有内容
     * @param <T>     目标类型泛型，降级时返回 {@code null}
     * @return 还原后的目标对象；降级或无可解析数据时返回 {@code null}
     */
    public static <T> T parseObjectOrMap(String json, Map<String, Object> dataMap) {
        return parseObjectOrMap(json, null, dataMap);
    }

    /**
     * 宽松模式（推荐）：带目标类型校验读取序列化字节
     *
     * @param bytes        序列化字节（信封或旧普通 JSON）
     * @param expectedType 期望的目标类型，为 {@code null} 时直接降级写入 Map
     * @param dataMap      降级数据承载容器，可为空
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象；未传目标类型、类型不可用或还原失败时写入 Map 并返回 {@code null}
     */
    public static <T> T parseObjectOrMap(byte[] bytes, Class<T> expectedType, Map<String, Object> dataMap) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        return parseObjectOrMap(new String(bytes, StandardCharsets.UTF_8), expectedType, dataMap);
    }

    /**
     * 宽松模式（推荐）：带目标类型校验读取 JSON 字符串
     *
     * @param json         JSON 字符串（信封或旧普通 JSON）
     * @param expectedType 期望的目标类型，为 {@code null} 时直接降级写入 Map
     * @param dataMap      降级数据承载容器，可为空
     * @param <T>          目标类型泛型
     * @return 还原后的目标对象；未传目标类型、类型不可用或还原失败时写入 Map 并返回 {@code null}
     */
    public static <T> T parseObjectOrMap(String json, Class<T> expectedType, Map<String, Object> dataMap) {
        if (StrUtil.isEmpty(json)) {
            return null;
        }
        ITypedPayloadFormat format = requireFormat();
        TypedPayloadEnvelope envelope = format.decodeEnvelope(json);
        if (envelope != null) {
            if (expectedType != null && StrUtil.isNotEmpty(envelope.getType()) && envelope.getPayload() != null) {
                Class<?> implClass = resolveTypeResolver().resolve(envelope.getType());
                if (implClass != null && isConcreteClass(implClass) && expectedType.isAssignableFrom(implClass)) {
                    try {
                        Object result = decodeEnvelopePayload(expectedType, implClass, envelope.getPayload());
                        if (result != null) {
                            return expectedType.cast(result);
                        }
                    } catch (Exception e) {
                        log.debug("类型化载荷无法还原为目标类型，降级写入Map: type={}, expectedType={}",
                            envelope.getType(), expectedType.getName(), e);
                    }
                }
            }
            fillDataMap(dataMap, envelope.getPayload());
            return null;
        }
        if (expectedType != null) {
            try {
                T plain = format.parsePlain(json, expectedType);
                if (plain != null) {
                    return plain;
                }
            } catch (Exception e) {
                log.debug("旧普通数据无法还原为目标类型，降级写入Map: expectedType={}", expectedType.getName(), e);
            }
        }
        Map<String, Object> rawMap = format.parsePlainMap(json);
        if (rawMap != null && dataMap != null) {
            rawMap.forEach((key, value) -> {
                if (key != null) {
                    dataMap.put(key, unwrapGeneric(value));
                }
            });
        }
        return null;
    }

    /**
     * 宽松模式（推荐）：读取集合类型信封字节，无法还原类型的元素按 Map 兜底
     *
     * @param bytes    序列化字节
     * @param dataList 无法还原类型的元素 Map 承接列表，可为空
     * @param <T>      元素泛型
     * @return 还原后的集合；非集合信封或无法解析时返回 {@code null}
     */
    public static <T> List<T> parseListOrMap(byte[] bytes, List<Map<String, Object>> dataList) {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        return parseListOrMap(new String(bytes, StandardCharsets.UTF_8), dataList);
    }

    /**
     * 宽松模式（推荐）：读取集合类型 JSON 字符串，无法还原类型的元素按 Map 兜底
     *
     * @param json     JSON 字符串
     * @param dataList 无法还原类型的元素 Map 承接列表，可为空
     * @param <T>      元素泛型
     * @return 还原后的集合；非集合信封或无法解析时返回 {@code null}
     */
    @SuppressWarnings("unchecked")
    public static <T> List<T> parseListOrMap(String json, List<Map<String, Object>> dataList) {
        if (StrUtil.isEmpty(json)) {
            return null;
        }
        ITypedPayloadFormat format = requireFormat();
        TypedPayloadEnvelope envelope = format.decodeEnvelope(json);
        if (envelope == null || StrUtil.isEmpty(envelope.getType()) || envelope.getPayload() == null) {
            return null;
        }
        Class<?> implClass = resolveTypeResolver().resolve(envelope.getType());
        if (implClass == null || !Collection.class.isAssignableFrom(implClass)
            || !(envelope.getPayload() instanceof Collection<?> payloadCollection)) {
            Object fallback = unwrapGeneric(envelope.getPayload());
            if (fallback instanceof Map<?, ?> map) {
                addMapTo(dataList, map);
            }
            return null;
        }
        List<T> result = new ArrayList<>(payloadCollection.size());
        for (Object element : payloadCollection) {
            result.add((T)decodeListElement(element, dataList));
        }
        return result;
    }

    /**
     * 获取当前生效的类型化载荷信封策略
     *
     * @return 类型化载荷信封策略
     */
    public static ITypedPayloadPolicy getPolicy() {
        ITypedPayloadPolicy cached = springPolicy;
        if (cached != null) {
            return cached;
        }
        try {
            ITypedPayloadPolicy bean = SpringUtil.getBean(ITypedPayloadPolicy.class);
            if (bean != null) {
                springPolicy = bean;
                return bean;
            }
        } catch (Exception ignored) {
            return DEFAULT_POLICY;
        }
        return DEFAULT_POLICY;
    }

    /**
     * 获取当前生效的序列化适配实现
     *
     * @return 序列化适配实现
     */
    static ITypedPayloadFormat requireFormat() {
        ITypedPayloadFormat cached = cachedFormat;
        if (cached != null) {
            return cached;
        }
        synchronized (TypedPayloadUtils.class) {
            if (cachedFormat != null) {
                return cachedFormat;
            }
            try {
                ITypedPayloadFormat bean = SpringUtil.getBean(ITypedPayloadFormat.class);
                if (bean != null) {
                    cachedFormat = bean;
                    return bean;
                }
            } catch (Exception ignored) {
                log.debug("容器中未获取到类型化载荷序列化实现，尝试 ServiceLoader 发现");
            }
            try {
                for (ITypedPayloadFormat format : ServiceLoader.load(ITypedPayloadFormat.class)) {
                    if (format != null) {
                        cachedFormat = format;
                        return format;
                    }
                }
            } catch (Exception e) {
                log.debug("ServiceLoader 发现类型化载荷序列化实现失败", e);
            }
        }
        AssertUtil.isTrueSystemError(true).i18n(CommonI18nConstant.TYPED_PAYLOAD_FORMAT_MISSING).throwIt();
        return null;
    }

    /**
     * 信封载荷绑定到具体实现类型
     *
     * @param expectedType 期望类型
     * @param implClass    信封声明的实现类
     * @param payload      载荷内容
     * @return 绑定结果
     */
    private static Object decodeEnvelopePayload(Class<?> expectedType, Class<?> implClass, Object payload) {
        if (Collection.class.isAssignableFrom(implClass) && payload instanceof Collection<?> collection) {
            Collection<Object> result = newCollection(implClass);
            for (Object element : collection) {
                result.add(decodeGenericElement(element));
            }
            return expectedType.cast(result);
        }
        if (Map.class.isAssignableFrom(implClass) && payload instanceof Map<?, ?> map) {
            Map<Object, Object> result = newMap(implClass);
            map.forEach((key, value) -> result.put(key, decodeGenericElement(value)));
            return expectedType.cast(result);
        }
        Object bound = requireFormat().convertPayload(payload, implClass);
        return bound == null ? null : expectedType.cast(bound);
    }

    /**
     * 解析集合元素（兼容内存对象、泛型 JSON Map 与嵌套信封）
     *
     * @param element 元素内容
     * @return 解析后的元素
     */
    private static Object decodeGenericElement(Object element) {
        if (element == null) {
            return null;
        }
        if (element instanceof TypedPayloadEnvelope envelope) {
            try {
                return parseObject(envelope, Object.class);
            } catch (Exception e) {
                return unwrapGeneric(envelope.getPayload());
            }
        }
        if (element instanceof Map<?, ?> map && isEnvelopeMap(map)) {
            TypedPayloadEnvelope envelope = new TypedPayloadEnvelope(String.valueOf(map.get(TypedPayloadEnvelope.TYPE_KEY)),
                map.get(TypedPayloadEnvelope.PAYLOAD_KEY));
            try {
                return parseObject(envelope, Object.class);
            } catch (Exception e) {
                return unwrapGeneric(envelope.getPayload());
            }
        }
        if (element instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>(collection.size());
            for (Object item : collection) {
                result.add(decodeGenericElement(item));
            }
            return result;
        }
        if (element instanceof Map<?, ?> map) {
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, value) -> {
                if (key != null) {
                    result.put(String.valueOf(key), decodeGenericElement(value));
                }
            });
            return result;
        }
        return element;
    }

    /**
     * 解析集合信封中的单个元素并收集降级 Map
     *
     * @param element  元素内容
     * @param dataList 降级 Map 承接列表，可为空
     * @return 解析后的元素
     */
    private static Object decodeListElement(Object element, List<Map<String, Object>> dataList) {
        if (element == null) {
            return null;
        }
        TypedPayloadEnvelope envelope = null;
        if (element instanceof TypedPayloadEnvelope typedEnvelope) {
            envelope = typedEnvelope;
        } else if (element instanceof Map<?, ?> map && isEnvelopeMap(map)) {
            envelope = new TypedPayloadEnvelope(String.valueOf(map.get(TypedPayloadEnvelope.TYPE_KEY)),
                map.get(TypedPayloadEnvelope.PAYLOAD_KEY));
        }
        if (envelope != null) {
            try {
                return parseObject(envelope, Object.class);
            } catch (Exception e) {
                Object fallback = unwrapGeneric(envelope.getPayload());
                if (fallback instanceof Map<?, ?> map) {
                    addMapTo(dataList, map);
                }
                return fallback;
            }
        }
        Object fallback = unwrapGeneric(element);
        if (fallback instanceof Map<?, ?> map) {
            addMapTo(dataList, map);
        }
        return fallback;
    }

    /**
     * 将通用 Map 数据写入承载容器
     *
     * @param dataList 承接列表，可为空
     * @param map      数据 Map
     */
    private static void addMapTo(List<Map<String, Object>> dataList, Map<?, ?> map) {
        if (dataList == null) {
            return;
        }
        Map<String, Object> copy = new LinkedHashMap<>();
        map.forEach((key, value) -> {
            if (key != null) {
                copy.put(String.valueOf(key), unwrapGeneric(value));
            }
        });
        dataList.add(copy);
    }

    /**
     * 分派到具体类型解析器
     *
     * @return 类型解析器
     */
    private static IPayloadTypeResolver resolveTypeResolver() {
        try {
            IPayloadTypeResolver resolver = SpringUtil.getBean(IPayloadTypeResolver.class);
            if (resolver != null) {
                return resolver;
            }
        } catch (Exception e) {
            log.debug("未获取到容器中的类型解析器，使用默认全限定类名解析实现", e);
        }
        return DEFAULT_TYPE_RESOLVER;
    }

    /**
     * 判断类型是否为可实例化的具体类
     *
     * @param clazz 待判断类型
     * @return 具体类返回 {@code true}
     */
    private static boolean isConcreteClass(Class<?> clazz) {
        return !clazz.isInterface() && !Modifier.isAbstract(clazz.getModifiers()) && !clazz.isPrimitive()
            && !clazz.isArray();
    }

    /**
     * 判断 Map 是否为类型化载荷信封结构
     *
     * @param map 待判断 Map
     * @return 信封结构返回 {@code true}
     */
    private static boolean isEnvelopeMap(Map<?, ?> map) {
        return map != null && map.size() == 2 && map.containsKey(TypedPayloadEnvelope.TYPE_KEY)
            && map.get(TypedPayloadEnvelope.TYPE_KEY) instanceof String
            && map.containsKey(TypedPayloadEnvelope.PAYLOAD_KEY);
    }

    /**
     * 递归剥除嵌套信封外壳，得到纯 Map/List/标量数据
     *
     * @param value 待处理数据
     * @return 剥除信封后的数据
     */
    private static Object unwrapGeneric(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof TypedPayloadEnvelope envelope) {
            return unwrapGeneric(envelope.getPayload());
        }
        if (value instanceof Map<?, ?> map) {
            if (isEnvelopeMap(map)) {
                return unwrapGeneric(map.get(TypedPayloadEnvelope.PAYLOAD_KEY));
            }
            Map<String, Object> result = new LinkedHashMap<>();
            map.forEach((key, item) -> {
                if (key != null) {
                    result.put(String.valueOf(key), unwrapGeneric(item));
                }
            });
            return result;
        }
        if (value instanceof Collection<?> collection) {
            List<Object> result = new ArrayList<>(collection.size());
            for (Object item : collection) {
                result.add(unwrapGeneric(item));
            }
            return result;
        }
        return value;
    }

    /**
     * 将载荷内容转为 Map 并写入承载容器
     *
     * @param dataMap 承载容器，可为空
     * @param payload 载荷内容
     */
    private static void fillDataMap(Map<String, Object> dataMap, Object payload) {
        if (dataMap == null || payload == null) {
            return;
        }
        Object normalized = unwrapGeneric(payload);
        if (normalized instanceof Map<?, ?> map) {
            map.forEach((key, value) -> {
                if (key != null) {
                    dataMap.put(String.valueOf(key), value);
                }
            });
        }
    }

    /**
     * 严格模式下旧普通数据解析失败时尝试 Map 兜底
     *
     * @param plainMap     解析出的 Map
     * @param expectedType 期望类型
     * @param <T>          期望类型泛型
     * @return 目标类型可承载 Map 时返回转换结果
     */
    @SuppressWarnings("unchecked")
    private static <T> T assertMapFallback(Map<String, Object> plainMap, Class<T> expectedType) {
        if (plainMap != null && expectedType.isAssignableFrom(LinkedHashMap.class)) {
            return (T)plainMap;
        }
        AssertUtil.isTrueSystemError(true).i18n(CommonI18nConstant.TYPED_PAYLOAD_PARSE_FAILED).throwIt();
        return null;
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
