package com.tbs.mq.v2.impl;

import com.tbs.common.data.ITransformer;
import com.tbs.common.error.AssertUtil;
import com.tbs.mq.v2.core.IMqMessagePayloadConverter;
import com.tbs.mq.v2.core.MqPayloadConverterRegistry;

/**
 * JSON 消息体转换器（v2 记录驱动模型 · 默认负载转换实现）
 * <p>
 * 委托 common 统一序列化入口 {@link ITransformer} 完成 bytes 与对象双向转换，格式标识为 {@code json}。
 * 生产端继续写入 payloadType/payloadFormat/contentType 消息头，消费端按 payloadFormat 选择同一实现。
 * 转换失败按系统错误抛出并携带目标类型，供生产端上溯；反序列化失败交由接收段捕获后 nak。
 * </p>
 *
 * @author abstergo
 * @since 2.0.0
 */
public class JsonMqPayloadConverter implements IMqMessagePayloadConverter {

    /**
     * JSON 负载的 MIME 内容类型
     */
    private static final String JSON_CONTENT_TYPE = "application/json";

    /**
     * 公共统一序列化入口
     */
    private final ITransformer<Object> transformer;

    /**
     * 构建 JSON 消息体转换器
     *
     * @param transformer 公共统一序列化入口
     */
    public JsonMqPayloadConverter(ITransformer<Object> transformer) {
        this.transformer = transformer;
    }

    @Override
    public String payloadFormat() {
        return MqPayloadConverterRegistry.JSON_PAYLOAD_FORMAT;
    }

    @Override
    public String contentType() {
        return JSON_CONTENT_TYPE;
    }

    /**
     * 将业务负载序列化为 JSON 字节
     *
     * @param payload 业务负载对象
     * @param clazz   负载类型
     * @param <T>     负载类型
     * @return 序列化后的字节数组
     */
    @Override
    public <T> byte[] convert(T payload, Class<T> clazz) {
        byte[] bytes = transformer.transform(payload);
        AssertUtil.isTrueSystemError(bytes == null)
            .i18n("mq.v2.payload.serialize.failed")
            .params(clazz == null ? null : clazz.getName())
            .throwIt();
        return bytes;
    }

    /**
     * 将 JSON 字节反序列化为业务负载
     *
     * @param payload 序列化字节
     * @param clazz   目标类型
     * @param <T>     目标类型
     * @return 反序列化后的业务负载对象
     */
    @Override
    public <T> T convert(byte[] payload, Class<T> clazz) {
        T value = transformer.reverseTransform(payload, clazz);
        AssertUtil.isTrueSystemError(value == null)
            .i18n("mq.v2.payload.deserialize.failed")
            .params(clazz == null ? null : clazz.getName())
            .throwIt();
        return value;
    }
}
