package com.tbs.mq.db.entity;

import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Data;

import java.io.Serializable;

/**
 * MQ 发送记录实体（v2 记录驱动模型 · 生产段）
 * <p>
 * 对应表 {@code mq_send_record}：仅作为发送结果流水表，只记录 messageId 与是否发送成功，
 * 不保存发送内容、路由元信息、时间线与失败摘要；每次发送结果追加一行，回查按主键倒序取最新一行。
 * 索引依据：回查按 message_id 定位（idx_message_id）；status 为状态列按规范保留单列索引（idx_status）。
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
     * 发送状态（是否发送成功）
     *
     * @see com.tbs.mq.v2.enums.MqSendStatusEnum
     */
    @Column(name = "status")
    private Integer status;

}
