package com.tbs.rabbitmqbroadcast.config;

import com.tbs.broadcast.publisher.impl.SimpleDistributedAcceptedPublishResult;
import com.tbs.broadcast.rabbitmq.property.RabbitMqProperty;
import com.tbs.broadcast.rabbitmq.support.SimpleRabbitMqSupport;
import com.tbs.common.util.base.BeanUtil;
import com.tbs.mq.v2.core.IMqMessageProcessor;
import com.tbs.mq.v2.core.IMqMessageReceiver;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.impl.InMemoryMqRecorder;
import com.tbs.rabbitmq.v2.RabbitMqMessageProcessor;
import com.tbs.rabbitmq.v2.RabbitMqMessageReceiver;
import jakarta.annotation.Resource;
import org.springframework.amqp.core.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ 广播能力装配配置
 * <p>
 * 仅由 {@code @EnableTbsRabbitMqBroadcast} 导入，不进入 async 广播包扫描；
 * 记录器实现类由配置驱动切换，单飞抢占器与消费者注册表复用宿主 MQ v2 基础设施 Bean。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(RabbitMqProperty.class)
public class RabbitMqBroadcastConfig {

    /**
     * RabbitMQ广播配置属性，提供记录器实现类的配置驱动切换
     */
    @Resource
    private RabbitMqProperty property;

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
     * 广播消息记录器：默认内存实现，按配置切换实现类
     *
     * @return 记录器，默认InMemoryMqRecorder
     */
    @Bean
    public IMqRecorder<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordRecorder() {
        return BeanUtil.<IMqRecorder<Message, SimpleDistributedAcceptedPublishResult>>buildBeanFromProperties(
            InMemoryMqRecorder::new, property.getRecorderImpl(), BeanUtil::buildByEmptyArgs);
    }

    /**
     * 广播消息接收器（接收段），绑定广播记录器
     *
     * @param broadcastRecordRecorder 广播记录器
     * @return 接收器
     */
    @Bean
    public IMqMessageReceiver<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordReceiver(
        IMqRecorder<Message, SimpleDistributedAcceptedPublishResult> broadcastRecordRecorder) {
        return new BroadcastMessageReceiver(broadcastRecordRecorder);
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
        BroadcastMessageReceiver(IMqRecorder<Message, SimpleDistributedAcceptedPublishResult> recorder) {
            super(recorder);
        }
    }

    /**
     * 广播分发器薄壳：分发逻辑厂商无关，仅固定负载类型使泛型可注入
     */
    static class BroadcastMessageProcessor extends RabbitMqMessageProcessor<SimpleDistributedAcceptedPublishResult> {
    }
}
