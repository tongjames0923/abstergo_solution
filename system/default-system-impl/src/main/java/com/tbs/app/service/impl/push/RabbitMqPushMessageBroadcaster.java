package com.tbs.app.service.impl.push;

import com.tbs.broadcast.publisher.IPublisher;
import com.tbs.push.api.cluster.IPushMessageBroadcaster;
import com.tbs.push.api.dispatch.IPushDispatcher;
import com.tbs.push.config.property.PushClusterProperty;
import com.tbs.push.model.message.PushMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 基于广播发布者的推送消息集群广播实现
 * <p>
 * 发布经{@link IPublisher}进入事件总线并由RabbitMQ扇出交换机制广播到全部实例，
 * 发布方自身同样经自己的队列收到回环事件后投递本机会话；广播发射失败时降级为本机直接投递，
 * 保证发布方本机会话至少可达并记录错误日志。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
@ConditionalOnProperty(prefix = "tbs.push.cluster", name = "enabled", havingValue = "true")
public class RabbitMqPushMessageBroadcaster implements IPushMessageBroadcaster {

    private static final Logger log = LoggerFactory.getLogger(RabbitMqPushMessageBroadcaster.class);

    /**
     * 事件发布者
     */
    private final IPublisher publisher;

    /**
     * 本机消息分发器（广播失败时的降级投递）
     */
    private final IPushDispatcher dispatcher;

    /**
     * 集群广播配置属性
     */
    private final PushClusterProperty clusterProperty;

    /**
     * 构造集群广播器
     *
     * @param publisher       事件发布者
     * @param dispatcher      本机消息分发器
     * @param clusterProperty 集群广播配置属性
     */
    public RabbitMqPushMessageBroadcaster(IPublisher publisher, IPushDispatcher dispatcher,
        PushClusterProperty clusterProperty) {
        this.publisher = publisher;
        this.dispatcher = dispatcher;
        this.clusterProperty = clusterProperty;
    }

    /**
     * 向集群广播待分发消息
     *
     * @param message 待分发消息
     */
    @Override
    public void broadcast(PushMessage message) {
        PushMessageEvent event = new PushMessageEvent(message);
        try {
            if (clusterProperty.isAsync()) {
                publisher.publishAsync(event);
            } else {
                publisher.publishSync(event);
            }
        } catch (Exception error) {
            log.error("推送消息集群广播失败，降级为本机投递, messageId:{}, topic:{}", message.getId(), message.getTopic(),
                error);
            fallbackLocal(message);
        }
    }

    /**
     * 广播失败时的本机降级投递
     *
     * @param message 待分发消息
     */
    private void fallbackLocal(PushMessage message) {
        try {
            dispatcher.dispatch(message);
        } catch (Exception error) {
            log.error("推送消息本机降级投递失败, messageId:{}", message.getId(), error);
        }
    }
}
