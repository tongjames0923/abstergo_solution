package com.tbs.app.config;

import com.tbs.broadcast.publisher.impl.SimpleDistributedAcceptedPublishResult;
import com.tbs.mq.v2.core.IMqMessageProcessor;
import com.tbs.mq.v2.core.IMqMessageReceiver;
import com.tbs.rabbitmq.v2.RabbitMqMessageProcessor;
import com.tbs.rabbitmq.v2.RabbitMqMessageReceiver;
import org.springframework.amqp.core.Message;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 分布式广播 v2 消费协作装配（配合 {@code SimpleRabbitMqSupport} 的 v2 上下文形态）
 * <p>
 * {@code AbstractRabbitMqSupport} 已迁移为 v2 {@code RabbitMqContext}：监听容器与接收→建档→分发 全链路由其父类自装配，本 config
 * 仅补广播负载类型所需的接收器/分发器协作 Bean（记录器由上下文声明记录器ID并从注册表解析）； 单飞抢占器（Redis 实现）与消费者注册表（内存实现）复用
 * {@link CdcV2ConsumerConfig} 的单例（按 contextId/负载类型天然隔离）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Configuration
public class BroadcastV2ConsumerConfig {

    /**
     * 广播消息接收器（接收段），记录器按上下文声明的记录器ID从注册表解析
     *
     * @return 接收器
     */
    @Bean
    public IMqMessageReceiver<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordReceiver() {
        return new BroadcastMessageReceiver();
    }

    /**
     * 广播消息分发器（分发段），消费者注册表由父类字段按类型注入
     *
     * @return 分发器
     */
    @Bean
    public IMqMessageProcessor<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordProcessor() {
        return new BroadcastMessageProcessor();
    }

    /**
     * 广播接收器薄壳：仅绑定传输层 Message 与广播负载类型，接收编排由父类承担
     */
    static class BroadcastMessageReceiver extends RabbitMqMessageReceiver<SimpleDistributedAcceptedPublishResult> {
    }

    /**
     * 广播分发器薄壳：分发逻辑厂商无关，仅固定负载类型使泛型可注入
     */
    static class BroadcastMessageProcessor extends RabbitMqMessageProcessor<SimpleDistributedAcceptedPublishResult> {
    }
}
