package com.tbs.mq.v2.core;

/**
 * 消息记录器注册中心
 * <p>
 * 上下文通过 {@link IMqContext#getRecorderId()} 声明期望的记录器ID，注册中心按ID解析容器内对应的
 * {@link IMqRecorder} Bean；未注册时直接抛出断言异常，不做静默回落。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public interface IMqRecorderRegistry {

    /**
     * 注册消息记录器
     *
     * @param recorder 消息记录器
     */
    void register(IMqRecorder recorder);

    /**
     * 注销消息记录器
     *
     * @param recorder 消息记录器
     */
    void unregister(IMqRecorder recorder);

    /**
     * 按记录器ID获取消息记录器
     * <p>
     * 记录器ID由上下文通过 {@link IMqContext#getRecorderId()} 声明；未找到时抛出断言异常（启动期失败），
     * 不回落任何默认实现。
     * </p>
     *
     * @param recorderId 记录器ID
     * @return 消息记录器，不为空
     */
    IMqRecorder getRecorder(Long recorderId);

}
