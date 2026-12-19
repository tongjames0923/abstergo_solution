package com.tbs.app.service.impl.push;

import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.push.model.message.PushMessage;

/**
 * 推送消息集群广播事件
 * <p>
 * 多实例部署时携带待分发消息经RabbitMQ广播到全部实例，
 * 各实例订阅者反序列化后只向本机会话投递；不参与发布回执与业务事务。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class PushMessageEvent extends SimpleEvent {

    private static final long serialVersionUID = 1L;

    /**
     * 事件名称，订阅者一律按此名称过滤
     */
    public static final String EVENT_NAME = "push-message-event";

    /**
     * 构造函数
     *
     * @param message 推送业务消息，不能为null
     */
    public PushMessageEvent(PushMessage message) {
        super("push-message-" + message.getId(), EVENT_NAME);
        setDataForSerialization(message);
    }
}
