package com.tbs.common.data.envelope;

import com.tbs.common.data.ITransformer;

/**
 * 类型化载荷字节转换器
 * <p>
 * 内部序列化 profile 的 {@link ITransformer} 实现，统一委托 {@link TypedPayloadUtils} 的
 * {@link TypedPayloadUtils#serialize(Object)} 与 {@link TypedPayloadUtils#deserialize(byte[], Class)}，
 * 保证第三方直接调用工具类与内部 MQ/Redis/事件链路的序列化行为一致。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TypedPayloadTransformer implements ITransformer<Object> {

    /**
     * 将对象转换为类型化字节
     *
     * @param value 待转换对象，可为空
     * @return 序列化字节，值为空或失败返回 {@code null}
     */
    @Override
    public byte[] transform(Object value) {
        return TypedPayloadUtils.serialize(value);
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
    public <T> T reverseTransform(byte[] value, Class<T> clazz) {
        return TypedPayloadUtils.deserialize(value, clazz);
    }
}
