package com.tbs.rabbitmq.v2;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.UuidUtil;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.enums.MqSendStatusEnum;
import com.tbs.mq.v2.producer.IMqMessageProducer;
import com.tbs.mq.v2.vo.MqMessageOutcomeVO;
import com.tbs.mq.v2.vo.MqSendRecordVO;
import lombok.extern.slf4j.Slf4j;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 带发送记录的消息生产者（v2 记录驱动模型 · 生产段装饰器）
 * <p>
 * 包裹任一厂商生产者，在投递前以 messageId 建 PENDING 记录，投递正常返回后置 SENT，
 * 抛异常置 SEND_FAILED 并原样重抛；messageId 为空时先发号并写回信封，确保记录与厂商消息同 ID。
 * 未建档成功不投递，避免发出无记录的消息；投递后的状态更新失败只记日志，不改变投递结果。
 * 重复 messageId 语义：至少一次投递，允许重发，状态以最后一次投递结果为准（已有记录保留首条建档信息）并告警；
 * 发送记录当前仅作留痕，补发与对账组件尚未接入。当前状态仅反映厂商客户端调用结果，broker 确认
 * （publisher confirm）尚未接入。
 * </p>
 *
 * @param <T> 业务负载类型
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class RecordingMqMessageProducer<T extends Serializable> implements IMqMessageProducer {

    /**
     * 被装饰的厂商生产者
     */
    private final IMqMessageProducer delegate;

    /**
     * 记录器，发送记录与消费记录共用同一实例
     */
    private final IMqRecorder<?, T> recorder;

    /**
     * 构造带发送记录的生产者
     *
     * @param delegate 被装饰的厂商生产者，不为空
     * @param recorder 记录器，不为空
     */
    public RecordingMqMessageProducer(IMqMessageProducer delegate, IMqRecorder<?, T> recorder) {
        this.delegate = delegate;
        this.recorder = recorder;
    }

    /**
     * 建档发送记录后投递，按投递结果推进状态
     *
     * @param message 待发送的消息信封，不为空
     */
    @Override
    @SuppressWarnings("unchecked")
    public void send(MqMessageOutcomeVO message) {
        AssertUtil.isTrueSystemError(message == null).i18n("mq.v2.outcome.message.required").throwIt();
        MqMessageOutcomeVO<T> envelope = (MqMessageOutcomeVO<T>)message;
        if (StrUtil.isEmpty(envelope.getMessageId())) {
            envelope.setMessageId(UuidUtil.getInstance().getUuidString());
        }
        boolean created = recorder.recordSend(MqSendRecordVO.<T>builder().messageId(envelope.getMessageId())
            .businessId(envelope.getBusinessId()).topic(envelope.getTopic()).routeKey(envelope.getRouteKey())
            .payloadFormat(envelope.getPayloadFormat()).payloadType(envelope.getPayloadType())
            .payload(envelope.getPayload()).headers(envelope.getHeaders()).status(MqSendStatusEnum.PENDING)
            .createTime(LocalDateTime.now()).build());
        if (!created) {
            log.warn("[MQ-v2] duplicate send record, resend with same messageId={}", envelope.getMessageId());
        }
        try {
            delegate.send(envelope);
        } catch (Exception e) {
            try {
                recorder.updateSend(envelope.getMessageId(), MqSendStatusEnum.SEND_FAILED, e);
            } catch (Exception recordError) {
                log.warn("[MQ-v2] update send record failed, messageId={}", envelope.getMessageId(), recordError);
            }
            throw e;
        }
        try {
            recorder.updateSend(envelope.getMessageId(), MqSendStatusEnum.SENT, null);
        } catch (Exception e) {
            log.warn("[MQ-v2] update send record failed, messageId={}", envelope.getMessageId(), e);
        }
    }
}
