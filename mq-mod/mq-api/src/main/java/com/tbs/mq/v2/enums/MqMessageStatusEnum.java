package com.tbs.mq.v2.enums;

import com.tbs.common.BaseEnum;

/**
 * 消息主记录状态枚举（v2 记录驱动模型 · 投递可靠性真源）
 * <p>
 * 描述一条消息在体系内的生命周期：接收建档 → 处理线程抢占分发 → 终态。
 * 状态机：RECEIVED → PROCESSED/FAILED；处理中语义由消息级单飞锁表达（带租约、崩溃自动释放），
 * 主记录不落中间态。其中 PROCESSED 仅代表分发完成，不等于全部消费者消费成功
 * （逐消费者成败见 {@code MqConsumeVO} 台账），FAILED 为分发级失败留痕、待回灌。
 * </p>
 */
public enum MqMessageStatusEnum implements BaseEnum<String> {
    /**
     * 已接收：建档成功进入待处理队列的初始态
     */
    RECEIVED(0, "received"),
    /**
     * 已处理：分发完成（不代表全员消费成功）
     * <p>
     * 编码 1 原为已删除的中间态 PROCESSING，按枚举编码不复用规范保留空号，不重新编号。
     * </p>
     */
    PROCESSED(2, "processed"),
    /**
     * 已失败：分发级异常留痕，等待记录层回灌重放
     */
    FAILED(3, "failed");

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

    MqMessageStatusEnum(Integer code, String value) {
        this.code = code;
        this.value = value;
    }
}
