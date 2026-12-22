package com.tbs.common.data.envelope;

import java.util.Map;

/**
 * 类型化载荷序列化适配 SPI
 * <p>
 * 隔离协议核心层与具体序列化实现（当前由 {@code com.tbs.common.data.envelope.jackson.JacksonTypedPayloadFormat}
 * 提供 Jackson 适配）。更换主序列化能力时仅需提供本接口的新实现并注册，核心协议与业务代码不变。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface ITypedPayloadFormat {

    /**
     * 将类型化信封序列化为字节
     *
     * @param envelope 类型化信封
     * @return 序列化字节，失败返回 {@code null}
     */
    byte[] serializeEnvelope(TypedPayloadEnvelope envelope);

    /**
     * 将类型化信封序列化为字符串
     *
     * @param envelope 类型化信封
     * @return 序列化字符串，失败返回 {@code null}
     */
    String serializeEnvelopeToString(TypedPayloadEnvelope envelope);

    /**
     * 将普通对象（不套外层信封）序列化为字节
     *
     * @param value 普通对象
     * @return 序列化字节，失败返回 {@code null}
     */
    byte[] serializePlain(Object value);

    /**
     * 解析信封结构，非信封数据返回 {@code null}
     *
     * @param data 序列化字节
     * @return 信封对象，非信封或解析失败返回 {@code null}
     */
    TypedPayloadEnvelope decodeEnvelope(byte[] data);

    /**
     * 解析信封结构，非信封数据返回 {@code null}
     *
     * @param data 序列化字符串
     * @return 信封对象，非信封或解析失败返回 {@code null}
     */
    TypedPayloadEnvelope decodeEnvelope(String data);

    /**
     * 将信封载荷内容绑定为目标类型
     *
     * @param payload     信封载荷内容
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 绑定后的目标对象
     */
    <T> T convertPayload(Object payload, Class<T> targetClass);

    /**
     * 按目标类型直接解析旧普通序列化数据（无信封兼容路径）
     *
     * @param data        普通序列化字节
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 目标对象，解析失败返回 {@code null}
     */
    <T> T parsePlain(byte[] data, Class<T> targetClass);

    /**
     * 按目标类型直接解析旧普通序列化数据（无信封兼容路径）
     *
     * @param data        普通序列化字符串
     * @param targetClass 目标类型
     * @param <T>         目标类型泛型
     * @return 目标对象，解析失败返回 {@code null}
     */
    <T> T parsePlain(String data, Class<T> targetClass);

    /**
     * 将旧普通序列化数据解析为 Map（宽松兜底路径）
     *
     * @param data 普通序列化字节
     * @return Map 数据，解析失败返回 {@code null}
     */
    Map<String, Object> parsePlainMap(byte[] data);

    /**
     * 将旧普通序列化数据解析为 Map（宽松兜底路径）
     *
     * @param data 普通序列化字符串
     * @return Map 数据，解析失败返回 {@code null}
     */
    Map<String, Object> parsePlainMap(String data);
}
