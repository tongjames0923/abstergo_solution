package com.tbs.mq.db.entity;

import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * MQ 消息主记录实体（v2 记录驱动模型）
 * <p>
 * 对应表 {@code mq_message_record}：以 contextId + nodeId + messageId 三元定位一条消息主记录，
 * 承载接收建档初始态与分发终态（PROCESSED/FAILED）及失败原因摘要；厂商原始消息不落库。
 * 索引依据：{@code get}/{@code record} 建档判存与状态推进按三元定位（idx_context_node_message）；
 * flag 为状态列，按规范保留单列索引（idx_flag）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@Entity
@Table(name = "mq_message_record",
    indexes = {@Index(name = "idx_context_node_message", columnList = "context_id,node_id,message_id"),
        @Index(name = "idx_flag", columnList = "flag")})
public class MqMessageRecordEntity implements Serializable {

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
     * 消息ID，与发送记录共用
     */
    @Column(name = "message_id", length = 128)
    private String messageId;

    /**
     * 业务标识
     */
    @Column(name = "business_id", length = 128)
    private String businessId;

    /**
     * 业务负载（JDK 序列化后 Base64 编码的文本）
     */
    @Column(name = "payload", columnDefinition = "longtext")
    private String payload;

    /**
     * 消息头（JDK 序列化后 Base64 编码的文本）
     */
    @Column(name = "headers", columnDefinition = "longtext")
    private String headers;

    /**
     * 主记录状态
     *
     * @see com.tbs.mq.v2.enums.MqMessageStatusEnum
     */
    @Column(name = "flag")
    private Integer flag;

    /**
     * 失败原因摘要（仅失败时写入）
     */
    @Column(name = "error_message", columnDefinition = "longtext")
    private String errorMessage;

    /**
     * 建档时间
     */
    @Column(name = "create_time")
    private Date createTime;

    /**
     * 状态最近一次更新时间
     */
    @Column(name = "update_time")
    private Date updateTime;

}
