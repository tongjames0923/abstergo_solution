package com.tbs.app.service.event;

import com.tbs.app.service.impl.push.PushMessageEvent;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.broadcast.subscriber.AbstractSubscriber;
import com.tbs.push.api.dispatch.IPushDispatcher;
import com.tbs.push.model.message.PushMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 推送消息集群广播订阅者
 * <p>
 * 每台实例独立消费自己的广播队列，收到消息后只调用本机分发器投递本机会话，
 * 不再二次广播也不写入消息源；处理异常仅记日志，由消息重试或信令拉取兜底。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
@ConditionalOnProperty(prefix = "tbs.push.cluster", name = "enabled", havingValue = "true")
public class PushMessageBroadcastSubscriber extends AbstractSubscriber {

    private static final Logger log = LoggerFactory.getLogger(PushMessageBroadcastSubscriber.class);

    /**
     * 本机消息分发器
     */
    private final IPushDispatcher dispatcher;

    /**
     * 构造广播订阅者
     *
     * @param dispatcher 本机消息分发器
     */
    public PushMessageBroadcastSubscriber(IPushDispatcher dispatcher) {
        this.dispatcher = dispatcher;
    }

    /**
     * 获取订阅者标识
     *
     * @return 订阅者标识
     */
    @Override
    public String getSubscriberId() {
        return "push-message-broadcast-subscriber";
    }

    /**
     * 判断是否支持指定事件
     *
     * @param eventId   事件标识
     * @param eventName 事件名称
     * @return 是否为推送消息广播事件
     */
    @Override
    public boolean supportEvent(String eventId, String eventName) {
        return PushMessageEvent.EVENT_NAME.equals(eventName);
    }

    /**
     * 判断是否支持指定发布者
     *
     * @param publisher 事件发布者身份
     * @return 恒为true
     */
    @Override
    public boolean supportPublisher(IPublisherIdentity publisher) {
        return true;
    }

    /**
     * 本机投递广播到的推送消息
     *
     * @param event     广播到的推送消息事件
     * @param publisher 事件发布者身份
     * @return 处理结果状态码
     */
    @Override
    protected int onReceive(IEvent event, IPublisherIdentity publisher) {
        if (!(event instanceof SimpleEvent)) {
            log.warn("推送消息广播事件类型不兼容，忽略处理, eventId:{}", event.getEventId());
            return RECEIVE_FAILED;
        }
        Object data = ((SimpleEvent)event).getDeserializedData();
        if (!(data instanceof PushMessage)) {
            log.warn("推送消息广播事件载荷无法解析, eventId:{}", event.getEventId());
            return RECEIVE_FAILED;
        }
        PushMessage message = (PushMessage)data;
        try {
            dispatcher.dispatch(message);
            return RECEIVE_SUCCESS;
        } catch (Exception error) {
            log.error("推送消息广播本机投递失败, messageId:{}, topic:{}", message.getId(), message.getTopic(), error);
            return RECEIVE_FAILED;
        }
    }
}
