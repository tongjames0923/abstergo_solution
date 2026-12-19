package com.tbs.mq.v2.enums;

import com.tbs.common.BaseEnum;

/**
 * 消息发送记录状态（v2 记录驱动模型 · 生产段）
 * <p>
 * 当前流程只在投递完成后记录结果：SENT / SEND_FAILED；SENT 仅代表厂商客户端调用正常返回，
 * 不代表 broker 已确认（publisher confirm 尚未接入）。PENDING 为早期投递前预建档状态，保留编码不再产出
 * （枚举编码不复用、不重新编号）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public enum MqSendStatusEnum implements BaseEnum<String> {
    /**
     * 待发送：早期投递前预建档状态，当前流程不再产出，保留编码不复用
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
