package com.tbs.mq.db.entity;

import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * MQ 消费台账实体（v2 记录驱动模型）
 * <p>
 * 对应表 {@code mq_consume_record}：记录“消息 × 消费者”单次分发的事后结果（contextId + nodeId + messageId 为三元业务身份键，
 * consumeId 细分同一消息的多消费者行，起止时间 + 成败状态 + 异常摘要）；写入前按三元业务判重，flag 为状态列按规范保留单列索引（idx_flag）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@Entity
@Table(name = "mq_consume_record", indexes = {@Index(name = "idx_flag", columnList = "flag"),
    @Index(name = "idx_context_node_message", columnList = "context_id,node_id,message_id")})
public class MqConsumeRecordEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键（应用侧雪花生成）
     */
    @Id
    @Column(name = "id")
    @SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)
    private Long id;

    /**
     * 消费上下文ID（队列级作用域）
     */
    @Column(name = "context_id")
    private Long contextId;

    /**
     * 节点ID（消费实例身份，三元业务身份键组成）
     */
    @Column(name = "node_id", length = 128)
    private String nodeId;

    /**
     * 消息ID
     */
    @Column(name = "message_id", length = 128)
    private String messageId;

    /**
     * 消费者ID，对应 {@code IMqConsumer.consumeId()}
     */
    @Column(name = "consume_id")
    private Integer consumeId;

    /**
     * 业务标识
     */
    @Column(name = "business_id", length = 128)
    private String businessId;

    /**
     * 消费开始时间
     */
    @Column(name = "consume_start_time")
    private Date consumeStartTime;

    /**
     * 消费结束时间
     */
    @Column(name = "consume_end_time")
    private Date consumeEndTime;

    /**
     * 行状态
     *
     * @see com.tbs.mq.v2.enums.MqMessageConsumeStatusEnum
     */
    @Column(name = "flag")
    private Integer flag;

    /**
     * 消费失败原因摘要（成功时为空）
     */
    @Column(name = "error_message", columnDefinition = "longtext")
    private String errorMessage;

}
