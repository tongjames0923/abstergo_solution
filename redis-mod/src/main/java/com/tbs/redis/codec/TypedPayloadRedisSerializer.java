package com.tbs.redis.codec;

import com.tbs.common.data.envelope.TypedPayloadUtils;
import io.netty.buffer.Unpooled;
import org.redisson.client.codec.BaseCodec;
import org.redisson.client.protocol.Decoder;
import org.redisson.client.protocol.Encoder;

import java.io.IOException;

/**
 * 类型化载荷 Redis 编解码器
 * <p>
 * Redisson Codec 实现：内部类型化序列化 profile 的默认 Redis 值编解码器，委托 {@link TypedPayloadUtils} 的
 * serialize/deserialize，非 final 对象或强制白名单类型（默认 Long）自动套用类型化信封还原运行时类型；
 * String 等 raw final 类型保持普通 JSON 语义，旧普通 JSON 数据读取兼容（无法还原类型时按原行为回落 Map）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadRedisSerializer extends BaseCodec {

    /**
     * 空字节数组（null 值编码结果）
     */
    private static final byte[] EMPTY_ARRAY = new byte[0];

    /**
     * 值解码器
     */
    private final Decoder<Object> decoder = (buf, state) -> {
        byte[] result = new byte[buf.readableBytes()];
        buf.readBytes(result);
        return deserialize(result);
    };

    /**
     * 值编码器
     */
    private final Encoder encoder = value -> Unpooled.wrappedBuffer(serialize(value));

    /**
     * 获取值解码器
     *
     * @return 值解码器
     */
    @Override
    public Decoder<Object> getValueDecoder() {
        return decoder;
    }

    /**
     * 获取值编码器
     *
     * @return 值编码器
     */
    @Override
    public Encoder getValueEncoder() {
        return encoder;
    }

    /**
     * 序列化 Redis 值
     *
     * @param value 待序列化值
     * @return 序列化字节
     * @throws IOException 序列化失败
     */
    private byte[] serialize(Object value) throws IOException {
        if (value == null) {
            return EMPTY_ARRAY;
        }
        try {
            byte[] bytes = TypedPayloadUtils.serialize(value);
            if (bytes == null) {
                throw new IOException("Redis值序列化失败: " + value.getClass().getName());
            }
            return bytes;
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException("Redis值序列化失败: " + value.getClass().getName(), e);
        }
    }

    /**
     * 反序列化 Redis 值
     *
     * @param bytes 序列化字节
     * @return 反序列化后的对象
     * @throws IOException 反序列化失败
     */
    private Object deserialize(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0) {
            return null;
        }
        try {
            return TypedPayloadUtils.deserialize(bytes, Object.class);
        } catch (Exception e) {
            throw new IOException("Redis值反序列化失败", e);
        }
    }
}
