package com.tbs.mq.db.entity;

import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * MQ 发送记录实体（v2 记录驱动模型 · 生产段）
 * <p>
 * 对应表 {@code mq_send_record}：按全局唯一 messageId 留痕一次发送的信封与结果；
 * 索引依据：发送记录建档判存/回查/状态推进按 message_id 定位（idx_message_id），
 * status 为状态列按规范保留单列索引（idx_status）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@Entity
@Table(name = "mq_send_record",
    indexes = {@Index(name = "idx_message_id", columnList = "message_id"),
        @Index(name = "idx_status", columnList = "status")})
public class MqSendRecordEntity implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键（应用侧雪花生成）
     */
    @Id
    @Column(name = "id")
    @SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)
    private Long id;

    /**
     * 消息ID，与消费侧主记录共用
     */
    @Column(name = "message_id", length = 128)
    private String messageId;

    /**
     * 业务标识
     */
    @Column(name = "business_id", length = 128)
    private String businessId;

    /**
     * 目标交换机
     */
    @Column(name = "topic", length = 255)
    private String topic;

    /**
     * 目标路由键
     */
    @Column(name = "route_key", length = 255)
    private String routeKey;

    /**
     * 负载格式
     */
    @Column(name = "payload_format", length = 32)
    private String payloadFormat;

    /**
     * 负载类型全限定名
     */
    @Column(name = "payload_type", length = 255)
    private String payloadType;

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
     * 发送状态
     *
     * @see com.tbs.mq.v2.enums.MqSendStatusEnum
     */
    @Column(name = "status")
    private Integer status;

    /**
     * 建档时间
     */
    @Column(name = "create_time")
    private Date createTime;

    /**
     * 状态最近一次推进时间，保留期按此计算
     */
    @Column(name = "status_time")
    private Date statusTime;

    /**
     * 厂商客户端调用正常返回的时间
     */
    @Column(name = "send_time")
    private Date sendTime;

    /**
     * 发送失败原因摘要（仅失败时写入）
     */
    @Column(name = "error_message", columnDefinition = "longtext")
    private String errorMessage;

}
