package com.tbs.common.data;

/**
 * 数据转换接口
 * <p>
 * 统一 bytes 与对象之间的序列化 SPI；默认 JSON 实现见 {@link com.tbs.common.data.impl.JsonTransformer}。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface ITransformer<V> {

    /**
     * 将对象转换为字节数组
     *
     * @param value 待转换对象
     * @return 字节数组，转换失败返回 null
     */
    byte[] transform(V value);

    /**
     * 将字节数组反向转换为指定类型
     *
     * @param value 字节数组
     * @param clazz 目标类型
     * @param <T>   目标类型泛型
     * @return 目标对象，转换失败返回 null
     */
    <T extends V> T reverseTransform(byte[] value, Class<T> clazz);
}
