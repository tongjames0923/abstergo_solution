package com.tbs.mq.v2.core;

/**
 * 消息记录器注册中心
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
     * 绑定上下文ID与消息记录器
     *
     * @param contextId 上下文ID
     * @param recorder  消息记录器
     */
    void bindRecorder(Long contextId, Long recorder);

    /**
     * 解绑上下文ID与消息记录器
     *
     * @param contextId 上下文ID
     */
    void unbindRecorder(Long contextId);

    /**
     * 获取消息记录器
     *
     * @param contextId 上下文ID
     * @return 消息记录器
     */
    IMqRecorder getRecorder(Long contextId);


}
