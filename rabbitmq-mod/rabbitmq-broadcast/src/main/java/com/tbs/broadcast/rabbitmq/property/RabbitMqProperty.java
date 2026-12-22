package com.tbs.broadcast.rabbitmq.property;

import com.tbs.common.config.property.DistributedIdentityProperty;
import com.tbs.rabbitmq.support.MqConsumerProperties;
import jakarta.annotation.Resource;
import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * RabbitMQ广播配置属性类（投递/消费解耦模型）
 * <p>
 * 绑定前缀 {@code tbs.rabbitmq}，传输层配置（队列/交换机/路由键/TTL/并发/死信等）继承框架级 {@link MqConsumerProperties}，
 * 本类只持有广播链路特有的身份属性：{@code recorderId}；{@code contextId}（消费哪些业务）与 {@code nodeId}（本实例是谁）
 * 分别是代码常量与框架级 {@link DistributedIdentityProperty}，均不随配置漂移。
 * 消费队列按 {@code tbs.broadcast.queue.{contextId}.{nodeId}} 命名，由 contextId 对齐投递端路由、nodeId 区分实例；
 * 构造时写入广播传输默认值，yml 覆盖同名项即可。
 * 不加 {@code @Component}，由 {@code RabbitMqBroadcastConfig} 经 {@code @EnableConfigurationProperties} 激活。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Data
@EqualsAndHashCode(callSuper = true)
@ConfigurationProperties("tbs.rabbitmq")
public class RabbitMqProperty extends MqConsumerProperties {

    /**
     * 广播交换机默认名称
     */
    private static final String DEFAULT_EXCHANGE = "tbs.broadcast.fanout.exchange";

    /**
     * 广播队列默认基础名（实际队列名为 基础名 + contextId + nodeId）
     */
    private static final String DEFAULT_QUEUE = "tbs.broadcast.queue";

    /**
     * 广播消息默认TTL（毫秒）
     */
    private static final long DEFAULT_MESSAGE_TTL = 60000L;

    /**
     * 广播链路消费上下文ID：硬编码常量（20000 段，广播基准 20010），与代码同生命周期，不随配置漂移
     */
    private static final Long CONTEXT_ID = 20010L;

    /**
     * 框架级分布式身份配置：nodeId 唯一来源
     */
    @Resource
    private DistributedIdentityProperty distributedIdentityProperty;

    /**
     * v2记录器ID：广播上下文声明使用的记录器，默认 DB 记录器ID 10003，需与容器内 IMqRecorder Bean 的记录器ID一致
     */
    private Long recorderId = 10003L;

    /**
     * 构造广播配置：写入传输层默认值（框架级 MqConsumerProperties 默认值面向通用 direct 链路，此处覆盖为广播语义）
     */
    public RabbitMqProperty() {
        setExchangeName(DEFAULT_EXCHANGE);
        setQueueName(DEFAULT_QUEUE);
        setExchangeType(ExchangeType.FANOUT);
        setMessageTtl(DEFAULT_MESSAGE_TTL);
    }

    /**
     * 广播上下文ID：硬编码常量，与代码同生命周期
     *
     * @return 上下文ID
     */
    public Long getContextId() {
        return CONTEXT_ID;
    }

    /**
     * 节点ID：委托框架级分布式身份配置
     *
     * @return 节点ID
     */
    public String getNodeId() {
        return distributedIdentityProperty.getNodeId();
    }

    /**
     * 广播实际队列名：基础队列名 + contextId + nodeId，按业务对齐投递、按实例隔离消费
     *
     * @return 广播队列名
     */
    public String getBroadcastQueueName() {
        return getQueueName() + "." + getContextId() + "." + getNodeId();
    }

    /**
     * 广播绑定路由键：以 contextId 作为业务路由标识（当前 fanout 交换机忽略该值，保留以对齐投递端语义）
     *
     * @return 路由键
     */
    public String getBroadcastRoutingKey() {
        return String.valueOf(getContextId());
    }
}
