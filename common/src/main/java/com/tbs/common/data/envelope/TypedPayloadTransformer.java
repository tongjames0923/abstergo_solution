package com.tbs.common.data.envelope;

import com.tbs.common.data.ITransformer;
import lombok.extern.slf4j.Slf4j;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 类型化载荷字节转换器
 * <p>
 * 内部序列化 profile 的 {@link ITransformer} 实现：非 final 根类型套用类型化信封后序列化，
 * final 根类型直接按普通 JSON 序列化（其内部非 final 字段仍由适配层自动套信封）。
 * 反序列化同时兼容信封格式与旧普通 JSON 格式，信封无法还原类型时按 Map 兜底（仅当目标类型可承载 Map）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public class TypedPayloadTransformer implements ITransformer<Object> {

    /**
     * 将对象转换为类型化字节
     *
     * @param value 待转换对象，可为空
     * @return 序列化字节，值为空或失败返回 {@code null}
     */
    @Override
    public byte[] transform(Object value) {
        if (value == null) {
            return null;
        }
        ITypedPayloadFormat format = TypedPayloadUtils.requireFormat();
        Class<?> valueClass = value.getClass();
        ITypedPayloadPolicy policy = TypedPayloadUtils.getPolicy();
        /*
         * ponytail: 内部字节序列化对除 String 外的根对象统一套类型化信封，避免 Long/LocalDateTime 等 final 类型
         * 被全局 Jackson 定制（如 Long→String）序列化后在无目标类型读取（Redis 值、Spring Cache Object）时类型失真；
         * 排除清单（@NoTypedPayload/配置）仍保持原样。
         */
        if (!policy.isExcludedType(valueClass) && !(value instanceof String)) {
            return format.serializeEnvelope(TypedPayloadUtils.encode(value));
        }
        return format.serializePlain(value);
    }

    /**
     * 将字节还原为目标类型对象，兼容信封与旧普通 JSON
     *
     * @param value 序列化字节
     * @param clazz 目标类型
     * @param <T>   目标类型泛型
     * @return 还原后的对象，无法还原返回 {@code null}
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> T reverseTransform(byte[] value, Class<T> clazz) {
        if (value == null || value.length == 0 || clazz == null) {
            return null;
        }
        ITypedPayloadFormat format = TypedPayloadUtils.requireFormat();
        try {
            TypedPayloadEnvelope envelope = format.decodeEnvelope(value);
            if (envelope != null) {
                try {
                    return TypedPayloadUtils.parseObject(envelope, clazz);
                } catch (Exception e) {
                    log.debug("类型化信封还原失败，尝试 Map 兜底: type={}, target={}", envelope.getType(), clazz.getName(),
                        e);
                    if (clazz.isAssignableFrom(LinkedHashMap.class)) {
                        Map<String, Object> fallback = new LinkedHashMap<>();
                        TypedPayloadUtils.parseObjectOrMap(value, clazz, fallback);
                        if (fallback.isEmpty()) {
                            return null;
                        }
                        try {
                            Object result = format.convertPayload(fallback, clazz);
                            if (result != null) {
                                return (T)result;
                            }
                        } catch (Exception convertError) {
                            log.debug("类型化信封 Map 兜底转换失败: target={}", clazz.getName(), convertError);
                        }
                        if (clazz.isInstance(fallback)) {
                            return (T)fallback;
                        }
                    }
                    return null;
                }
            }
            T plain = format.parsePlain(value, clazz);
            if (plain != null) {
                return plain;
            }
            Map<String, Object> plainMap = format.parsePlainMap(value);
            if (plainMap != null && clazz.isAssignableFrom(LinkedHashMap.class)) {
                return (T)plainMap;
            }
            return null;
        } catch (Exception e) {
            log.debug("类型化载荷反序列化失败: target={}", clazz.getName(), e);
            return null;
        }
    }
}
