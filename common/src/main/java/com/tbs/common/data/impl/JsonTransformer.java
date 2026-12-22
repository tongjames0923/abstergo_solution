package com.tbs.common.data.impl;

import com.tbs.common.data.ITransformer;
import com.tbs.common.util.base.JsonUtils;

/**
 * JSON 转换器
 * <p>
 * 基于 {@link JsonUtils} 的对象字节转换默认实现，作为 common 统一序列化入口的默认 Bean 委托对象。
 * </p>
 *
 * @param <T> 转换对象类型
 * @author abstergo
 * @since 1.0.0
 */
public class JsonTransformer<T> implements ITransformer<T> {

    /**
     * 将对象序列化为 JSON 字节数组
     *
     * @param value 待转换对象
     * @return JSON 字节数组，失败返回 null
     */
    @Override
    public byte[] transform(T value) {
        return JsonUtils.toJSONBytes(value);
    }

    /**
     * 将 JSON 字节数组反序列化为指定类型
     *
     * @param value 字节数组
     * @param clazz 目标类型
     * @param <T1>  目标类型泛型
     * @return 目标对象，失败返回 null
     */
    @Override
    public <T1 extends T> T1 reverseTransform(byte[] value, Class<T1> clazz) {
        return JsonUtils.parseObject(value, clazz);
    }
}
