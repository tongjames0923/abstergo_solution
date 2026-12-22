package com.tbs.logging.v2;

import com.tbs.logging.form.LoggingRecordForm;
import com.tbs.mq.db.DbMqRecorder;
import com.tbs.rabbitmq.support.MqConsumerProperties;
import com.tbs.rabbitmq.v2.RabbitMqContext;
import lombok.extern.slf4j.Slf4j;

/**
 * 日志记录消费上下文（MQ v2 记录驱动模型 · 容器推送/原生批量监听形态的日志落地）
 * <p>
 * 复用 {@link RabbitMqContext} 的自装配监听容器 + 建档确认全链路，负载类型固定为 {@link LoggingRecordForm}。 存量 v1 消费者（{@code DbLogWriter}）已随 v2
 * 全面替换下线，本上下文直接接管原队列 {@code systemLog} （交换机 {@code tbs.log.queue} / 路由键 {@code systemLog} 均不变，投递端无需改动）； 投递端携带
 * payloadType/payloadFormat/contentType 头，接收段走 v2 原生负载转换器精确反序列化。
 * </p>
 * <p>
 * 非 Spring 注解类，由日志模块 config 以 {@code @Bean} 装配；父类的协作 Bean（receiver/processor/记录器注册表/
 * monopolizer）与传输层依赖（ConnectionFactory/AmqpAdmin）按类型注入。记录器采用 DB 实现（mq-db 自动装配），
 * 上下文通过 {@link #getRecorderId()} 声明使用 {@link DbMqRecorder#RECORDER_ID}，主记录/台账/发送记录落表、重启不丢。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class LoggingRecordRabbitMqContext extends RabbitMqContext<LoggingRecordForm> {

    /**
     * 消费队列名：v1 消费者已下线，直接接管原 {@code systemLog} 队列，无并行、无双写
     */
    private static final String QUEUE_NAME = "systemLog";

    /**
     * 沿用既有交换机，不改动生产端
     */
    private static final String EXCHANGE_NAME = "tbs.log.queue";

    /**
     * 路由键，与投递端保持一致
     */
    private static final String ROUTING_KEY = "systemLog";

    /**
     * 上下文ID：记录层按此隔离本队列的消息与台账归属，全局唯一
     */
    private static final Long CONTEXT_ID = 20002L;

    /**
     * 业务负载类型，消费者注册与分发回查的路由键
     *
     * @return {@link LoggingRecordForm} 类型
     */
    @Override
    public Class<LoggingRecordForm> getMessagePayloadType() {
        return LoggingRecordForm.class;
    }

    /**
     * 上下文（队列级）身份标识
     *
     * @return 上下文ID
     */
    @Override
    public Long getContextId() {
        return CONTEXT_ID;
    }

    /**
     * 节点ID：日志为共享队列（B模型，多实例竞争消费），nodeId 不参与身份键，固定值使三元退化为二元
     * <p>
     * ponytail: 固定值放弃"按实例区分台账"的口径；若日志链路未来改为每实例独立队列，改为覆盖为框架级 nodeId 即可。
     * </p>
     *
     * @return 固定节点标识
     */
    @Override
    public String getNodeId() {
        return "shared";
    }

    /**
     * 上下文声明使用的记录器ID：日志链路使用 DB 记录器，缺失即启动失败
     *
     * @return 记录器ID
     */
    @Override
    public Long getRecorderId() {
        return DbMqRecorder.RECORDER_ID;
    }

    /**
     * 提供消费传输层配置：接管原队列 {@code systemLog}，复用既有交换机/路由键，手动 ack（父类默认），保持单条投递语义
     *
     * @return 消费者传输配置
     */
    @Override
    protected MqConsumerProperties getMqConsumerProperties() {
        return MqConsumerProperties.builder(QUEUE_NAME).exchange(EXCHANGE_NAME).routingKey(ROUTING_KEY)
            .prefetchCount(250).build();
    }
}
