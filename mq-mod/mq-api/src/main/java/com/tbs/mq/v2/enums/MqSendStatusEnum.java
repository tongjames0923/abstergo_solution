package com.tbs.mq.v2.enums;

import com.tbs.common.BaseEnum;

/**
 * 消息发送记录状态（v2 记录驱动模型 · 生产段）
 * <p>
 * 描述一条消息在发送侧的生命周期：建档待发 → 本地投递完成 → 投递失败。
 * 状态机：PENDING → SENT / SEND_FAILED；SENT 仅代表厂商客户端调用正常返回，
 * 不代表 broker 已确认（publisher confirm 尚未接入）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public enum MqSendStatusEnum implements BaseEnum<String> {
    /**
     * 待发送：发送记录已建档，厂商投递尚未调用
     */
    PENDING(0, "pending"),
    /**
     * 已发送：厂商客户端调用正常返回
     */
    SENT(1, "sent"),
    /**
     * 发送失败：厂商客户端调用抛出异常
     */
    SEND_FAILED(2, "send_failed");

    /**
     * 存储编码，落库使用
     */
    private Integer code;
    /**
     * 状态描述值
     */
    private String value;

    @Override
    public Integer getCode() {
        return code;
    }

    @Override
    public String getValue() {
        return value;
    }

    MqSendStatusEnum(Integer code, String value) {
        this.code = code;
        this.value = value;
    }
}
