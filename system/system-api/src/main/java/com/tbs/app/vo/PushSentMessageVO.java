package com.tbs.app.vo;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Date;

/**
 * 已发送消息列表行视图
 * <p>
 * 管理端发送记录列表数据：消息本体字段 + 投递关系规模（receiverCount 为 fan-out 落库接收人数）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class PushSentMessageVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 消息ID
     */
    private Long messageId;

    /**
     * 业务主题
     */
    private String topic;

    /**
     * 消息类型
     */
    private String msgType;

    /**
     * 标题
     */
    private String title;

    /**
     * 正文
     */
    private String content;

    /**
     * 优先级
     */
    private String priority;

    /**
     * 发送者展示标识
     */
    private String sender;

    /**
     * 点击跳转地址
     */
    private String url;

    /**
     * 发送时间（消息创建时间）
     */
    private Date createTime;

    /**
     * 投递接收人数（push_message_receiver 关系行数）
     */
    private Integer receiverCount;
}
