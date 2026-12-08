package com.tbs.mq.v2.vo;

import com.tbs.mq.v2.enums.MqSendStatusEnum;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.Map;

/**
 * 消息发送记录VO（v2 记录驱动模型 · 生产段）
 * <p>
 * 与消费侧 {@link MqMessageIncomeVO} 以同一个 messageId 关联，记录一次发送的信封内容与结果；
 * messageId 全局唯一，故发送记录不依赖上下文作用域，可直接按 messageId 回查。
 * </p>
 *
 * @param <T> 业务负载类型
 * @author tongj
 * @since 2.0.0
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@Builder
public class MqSendRecordVO<T extends Serializable> implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 消息ID，与消费侧主记录共用
     */
    private String messageId;
    /**
     * 业务标识
     */
    private String businessId;
    /**
     * 目标交换机
     */
    private String topic;
    /**
     * 目标路由键
     */
    private String routeKey;
    /**
     * 负载格式
     */
    private String payloadFormat;
    /**
     * 负载类型全限定名
     */
    private String payloadType;
    /**
     * 业务负载
     */
    private T payload;
    /**
     * 消息头
     */
    private Map<String, String> headers;
    /**
     * 发送状态，见 {@link MqSendStatusEnum}
     */
    private MqSendStatusEnum status;
    /**
     * 建档时间
     */
    private LocalDateTime createTime;
    /**
     * 状态最近一次推进时间，保留期按此计算
     */
    private LocalDateTime statusTime;
    /**
     * 厂商客户端调用正常返回的时间
     */
    private LocalDateTime sendTime;
    /**
     * 发送失败原因，仅保留异常摘要，不序列化异常对象
     */
    private String errorMessage;
}
