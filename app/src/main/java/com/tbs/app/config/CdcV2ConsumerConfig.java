package com.tbs.app.config;

import com.tbs.cdc.model.CdcEvent;
import com.tbs.mq.db.DbMqRecorder;
import com.tbs.mq.v2.consume.IConsumerRegistry;
import com.tbs.mq.v2.consume.IMqConsumer;
import com.tbs.mq.v2.core.IMqMessageMonopolizer;
import com.tbs.mq.v2.core.IMqMessageProcessor;
import com.tbs.mq.v2.core.IMqMessageReceiver;
import com.tbs.mq.v2.impl.InMemoryConsumerRegistry;
import com.tbs.rabbitmq.support.MqConsumerProperties;
import com.tbs.rabbitmq.v2.RabbitMqContext;
import com.tbs.rabbitmq.v2.RabbitMqMessageProcessor;
import com.tbs.rabbitmq.v2.RabbitMqMessageReceiver;
import com.tbs.redis.mq.RedisMqMessageMonopolizer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.Message;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;

/**
 * CDC 事件 v2 消费链路装配（替代 v1 {@code AbstractMqConsumer} 直连消费）
 * <p>
 * 按 v2 记录驱动模型组装接收→台账→分发全链路，消费队列 {@code cdc.erp.e10}（交换机与绑定由 cdc-service 生产端声明，本侧仅挂队列，与 v1 形态一致）。记录器由上下文声明记录器ID并从注册表解析（选用
 * DB 实现：mq-db 自动装配的 {@link DbMqRecorder}，主记录/台账/发送记录落表），单飞抢占器为 Redis 实现（跨实例单飞），
 * 消费者注册表仍为进程内实现（路由对象无法跨实例序列化）；协作者均刻意不加 {@code @Component}，集中由本 config 装配；
 * 消费动作为 log 输出（沿用原 {@code sqlServerConsumer} 行为），业务消费者实现 {@link IMqConsumer} 注册进注册表即可替换。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Configuration
public class CdcV2ConsumerConfig {

    /**
     * 消费上下文ID：记录层按此隔离本队列的消息与台账归属，全局唯一（日志上下文占用 20002，广播默认占用 20010）
     */
    private static final Long CDC_CONTEXT_ID = 20003L;

    /**
     * CDC 消息单飞抢占器（Redis 实现，保证同一消息在集群内不被并行重处理）
     *
     * @return 抢占器，按上下文ID + messageId 加分布式锁
     */
    @Bean
    public IMqMessageMonopolizer cdcRecordMonopolizer() {
        return new RedisMqMessageMonopolizer();
    }

    /**
     * CDC 消费者注册表（内存实现，按负载类型路由消费者）
     *
     * @return 注册表
     */
    @Bean
    public IConsumerRegistry cdcConsumerRegistry() {
        return new InMemoryConsumerRegistry();
    }

    /**
     * CDC 消息接收器（接收段），记录器按上下文声明的记录器ID从注册表解析
     *
     * @return 接收器
     */
    @Bean
    public IMqMessageReceiver<Message, CdcEvent> cdcRecordReceiver() {
        return new CdcMessageReceiver();
    }

    /**
     * CDC 消息分发器（分发段），消费者注册表由父类字段按类型注入
     *
     * @return 分发器
     */
    @Bean
    public IMqMessageProcessor<Message, CdcEvent> cdcRecordProcessor() {
        return new CdcMessageProcessor();
    }

    /**
     * CDC 事件消费者，创建即注册进注册表，供分发段按负载类型回查
     *
     * @param cdcConsumerRegistry 消费者注册表
     * @return CDC 消费者
     */
    @Bean
    public IMqConsumer<CdcEvent> cdcEventConsumer(IConsumerRegistry cdcConsumerRegistry) {
        CdcEventConsumer consumer = new CdcEventConsumer();
        cdcConsumerRegistry.register(consumer, CdcEvent.class);
        return consumer;
    }

    /**
     * CDC v2 消费上下文：自装配监听容器 + 建档确认全链路
     *
     * @return 消费上下文
     */
    @Bean
    @DependsOn("cdcEventConsumer")
    public CdcRabbitMqContext cdcRecordContext() {
        return new CdcRabbitMqContext();
    }

    /**
     * CDC 接收器薄壳：仅绑定传输层 Message 与负载 CdcEvent，接收编排全部由父类承担
     */
    static class CdcMessageReceiver extends RabbitMqMessageReceiver<CdcEvent> {

    }

    /**
     * CDC 分发器薄壳：分发逻辑厂商无关，仅固定负载类型使泛型可注入
     */
    static class CdcMessageProcessor extends RabbitMqMessageProcessor<CdcEvent> {
    }

    /**
     * CDC 消费上下文：沿用 v1 的队列名，交换机/绑定由 cdc-service 生产端声明，本侧不重复声明
     */
    static class CdcRabbitMqContext extends RabbitMqContext<CdcEvent> {

        @Override
        public Class<CdcEvent> getMessagePayloadType() {
            return CdcEvent.class;
        }

        @Override
        public Long getContextId() {
            return CDC_CONTEXT_ID;
        }

        /**
         * 节点ID：CDC 为共享队列（B模型，多实例竞争消费），nodeId 不参与身份键，固定值使三元退化为二元
         * <p>
         * ponytail: 固定值放弃"按实例区分台账"的口径；若 CDC 链路未来改为每实例独立队列，改为覆盖为框架级 nodeId 即可。
         * </p>
         *
         * @return 固定节点标识
         */
        @Override
        public String getNodeId() {
            return "shared";
        }

        /**
         * 上下文声明使用的记录器ID：CDC 链路使用 DB 记录器，缺失即启动失败
         *
         * @return 记录器ID
         */
        @Override
        public Long getRecorderId() {
            return DbMqRecorder.RECORDER_ID;
        }

        @Override
        protected MqConsumerProperties getMqConsumerProperties() {
            return MqConsumerProperties.builder("cdc.erp.e10").prefetchCount(250).build();
        }
    }

    /**
     * CDC 事件消费者：消费动作沿用原 v1 {@code sqlServerConsumer} 的日志输出
     */
    @Slf4j
    static class CdcEventConsumer implements IMqConsumer<CdcEvent> {

        @Override
        public String businessId() {
            return "cdc";
        }

        @Override
        public Integer consumeId() {
            return 1;
        }

        @Override
        public void consume(CdcEvent message) {
            log.info("Received message: {}", message);
        }
    }
}
