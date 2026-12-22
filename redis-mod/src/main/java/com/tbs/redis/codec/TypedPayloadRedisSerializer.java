package com.tbs.redis.codec;

import com.tbs.common.data.envelope.TypedPayloadUtils;
import org.springframework.data.redis.serializer.RedisSerializer;
import org.springframework.data.redis.serializer.SerializationException;

/**
 * 类型化载荷 Redis 值序列化器
 * <p>
 * 内部类型化序列化 profile 的默认 Redis 值编解码实现：委托 {@link TypedPayloadUtils} 的
 * {@code serialize/deserialize}，非 final 对象或强制白名单类型（默认 Long）自动套用类型化信封还原运行时类型；
 * String 等 raw final 类型保持普通 JSON 语义，旧普通 JSON 数据读取兼容（无法还原类型时按原行为回落 Map）。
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
            byte[] bytes = TypedPayloadUtils.serialize(value);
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
            return TypedPayloadUtils.deserialize(bytes, Object.class);
        } catch (Exception e) {
            throw new SerializationException("Redis值反序列化失败", e);
        }
    }
}
