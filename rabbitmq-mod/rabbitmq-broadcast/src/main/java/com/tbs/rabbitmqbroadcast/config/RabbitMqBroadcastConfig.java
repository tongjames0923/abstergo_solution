package com.tbs.rabbitmqbroadcast.config;

import com.tbs.broadcast.publisher.impl.SimpleDistributedAcceptedPublishResult;
import com.tbs.broadcast.rabbitmq.property.RabbitMqProperty;
import com.tbs.broadcast.rabbitmq.support.SimpleRabbitMqSupport;
import com.tbs.mq.v2.core.IMqMessageProcessor;
import com.tbs.mq.v2.core.IMqMessageReceiver;
import com.tbs.rabbitmq.v2.RabbitMqMessageProcessor;
import com.tbs.rabbitmq.v2.RabbitMqMessageReceiver;
import org.springframework.amqp.core.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 广播能力装配配置
 * <p>
 * 仅由 {@code @EnableTbsRabbitMqBroadcast} 导入，不进入 async 广播包扫描；
 * 记录器复用宿主 MQ v2 基础设施 Bean（上下文按 {@code recorderId} 从注册表解析），
 * 单飞抢占器与消费者注册表同样复用宿主 Bean。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(RabbitMqProperty.class)
public class RabbitMqBroadcastConfig {

    /**
     * RabbitMQ广播支持：默认开箱实现，宿主可自定义同类型Bean覆盖
     *
     * @return 广播支持实例
     */
    @Bean
    @ConditionalOnMissingBean(SimpleRabbitMqSupport.class)
    public SimpleRabbitMqSupport simpleRabbitMqSupport() {
        return new SimpleRabbitMqSupport();
    }

    /**
     * 广播消息接收器（接收段），记录器按上下文声明的 recorderId 从注册表解析
     *
     * @return 接收器
     */
    @Bean
    public IMqMessageReceiver<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordReceiver() {
        return new BroadcastMessageReceiver();
    }

    /**
     * 广播消息分发器（分发段），消费者注册表由框架按类型注入
     *
     * @return 分发器
     */
    @Bean
    public IMqMessageProcessor<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordProcessor() {
        return new BroadcastMessageProcessor();
    }

    /**
     * 广播接收器薄壳：仅绑定传输层Message与广播负载类型，接收编排由父类承担
     */
    static class BroadcastMessageReceiver extends RabbitMqMessageReceiver<SimpleDistributedAcceptedPublishResult> {
        BroadcastMessageReceiver() {
            super();
        }
    }

    /**
     * 广播分发器薄壳：分发逻辑厂商无关，仅固定负载类型使泛型可注入
     */
    static class BroadcastMessageProcessor extends RabbitMqMessageProcessor<SimpleDistributedAcceptedPublishResult> {
    }
}
