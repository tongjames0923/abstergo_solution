package com.tbs.broadcast.rabbitmq.property;

import com.tbs.rabbitmq.support.MqConsumerProperties;
import jakarta.annotation.PostConstruct;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.UUID;

/**
 * RabbitMQ配置属性类
 * <p>
 * 用于绑定tbs.rabbitmq前缀的配置属性，提供RabbitMQ的基本配置信息
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@ConfigurationProperties("tbs.rabbitmq")
@Data
public class RabbitMqProperty {

    /**
     * v2消费上下文ID基准值：未显式配置时按 nodeId 派生多实例作用域
     */
    private static final long BASE_CONTEXT_ID = 20010L;

    /**
     * v2消费上下文ID派生范围：nodeId 哈希偏移量上限，避免长整型溢出
     */
    private static final long CONTEXT_ID_NODE_RANGE = 100000L;

    /**
     * 交换机名称
     */
    private String exchangeName = "tbs.broadcast.fanout.exchange";

    /**
     * 队列名称
     */
    private String queueName = "tbs.broadcast.queue";

    /**
     * 路由键
     */
    private String routingKey = "tbs.broadcast.routing.key";

    /**
	 * 交换机类型：广播链路使用扇出交换机，每个实例绑定独立队列
	 */
	private MqConsumerProperties.ExchangeType exchangeType = MqConsumerProperties.ExchangeType.FANOUT;

	/**
     * 节点ID，为空时启动时自动生成UUID
     */
    private String nodeId;

    /**
     * v2消费上下文ID：记录层按此隔离广播队列的消息与台账归属，多广播实例必须各不相同。
     * 默认按 nodeId 派生，显式配置时以配置值为准（需自行保证实例间不同）。
     */
    private Long contextId;

    /**
     * v2记录器ID：广播上下文声明使用的记录器，默认 DB 记录器ID 10003，需与容器内 IMqRecorder Bean 的记录器ID一致
     */
    private Long recorderId = 10003L;

    /**
     * 消息TTL（毫秒），默认60秒
     */
    private long messageTtl = 60000;

    /**
     * 消费者最大重试次数，超过后消息将被丢弃或路由到死信队列
     */
    private int maxRetryCount = 3;

    /**
     * 消费者并发度，格式："min-max"，如 "1-5"，默认 "1-1"
     */
    private String consumerConcurrency = "1-1";

    /**
     * 死信交换机名称，为空则不启用死信队列
     */
    private String deadLetterExchange;

    /**
     * 死信队列名称
     */
    private String deadLetterQueue;

	/**
	 * 节点ID缺省时生成UUID，保证每个实例拥有独立的广播队列名
	 */
	@PostConstruct
	public void initNodeId() {
		if (nodeId == null || nodeId.trim().isEmpty()) {
			nodeId = UUID.randomUUID().toString();
		}
	}

	/**
	 * 广播上下文ID：显式配置优先，未配置时按 nodeId 派生，保证多实例作用域隔离
	 *
	 * @return 上下文ID
	 */
	public Long getContextId() {
		if (contextId != null) {
			return contextId;
		}
		return BASE_CONTEXT_ID + Math.abs(nodeId.hashCode() % CONTEXT_ID_NODE_RANGE);
	}

}
