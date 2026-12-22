package com.tbs.redis.codec;

import com.tbs.common.data.envelope.TypedPayloadTransformer;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

/**
 * 类型化载荷 Redis 值序列化器
 * <p>
 * 内部类型化序列化 profile 的默认 Redis 值编解码实现：通过 {@link TypedPayloadTransformer}
 * 序列化非 final 对象时自动套用类型化信封，读取时还原运行时类型；字符串等 final 类型保持普通 JSON 语义，
 * 旧普通 JSON 数据读取兼容（无法还原类型时按原行为回落 Map）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadRedisSerializer implements RedisSerializer<Object> {

    /**
     * 空字节数组（与 Spring 默认 Redis 序列化器一致）
     */
    private static final byte[] EMPTY_ARRAY = new byte[0];

    /**
     * 内部类型化序列化转换器
     */
    private final TypedPayloadTransformer transformer = new TypedPayloadTransformer();

    /**
     * 序列化 Redis 值
     *
     * @param value 待序列化值
     * @return 序列化字节
     * @throws SerializationException 序列化失败
     */
    @Override
    public byte[] serialize(Object value) throws SerializationException {
        if (value == null) {
            return EMPTY_ARRAY;
        }
        try {
            byte[] bytes = transformer.transform(value);
            if (bytes == null) {
                throw new SerializationException("Redis值序列化失败: " + value.getClass().getName());
            }
            return bytes;
        } catch (SerializationException e) {
            throw e;
        } catch (Exception e) {
            throw new SerializationException("Redis值序列化失败: " + value.getClass().getName(), e);
        }
    }

    /**
     * 反序列化 Redis 值
     *
     * @param bytes 序列化字节
     * @return 反序列化后的对象
     * @throws SerializationException 反序列化失败
     */
    @Override
    public Object deserialize(byte[] bytes) throws SerializationException {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return transformer.reverseTransform(bytes, Object.class);
        } catch (Exception e) {
            throw new SerializationException("Redis值反序列化失败", e);
        }
    }
}
