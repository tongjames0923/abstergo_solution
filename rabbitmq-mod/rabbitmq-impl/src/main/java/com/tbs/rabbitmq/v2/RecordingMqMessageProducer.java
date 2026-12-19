package com.tbs.rabbitmq.v2;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.UuidUtil;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.enums.MqSendStatusEnum;
import com.tbs.mq.v2.producer.IMqMessageProducer;
import com.tbs.mq.v2.vo.MqMessageOutcomeVO;
import lombok.extern.slf4j.Slf4j;

import java.io.Serializable;

/**
 * 带发送结果记录的消息生产者（v2 记录驱动模型 · 生产段装饰器）
 * <p>
 * 包裹任一厂商生产者：投递返回后记录 SENT，抛异常记录 SEND_FAILED 并原样重抛；messageId 为空时先发号并写回信封，
 * 确保发送结果记录与厂商消息同 ID。投递前不再预建档，发送结果记录失败只记日志，不改变投递结果；
 * 发送记录当前仅作生产端留痕（DB 版为 insert-only 流水），补发与对账组件尚未接入；
 * 状态仅反映厂商客户端调用结果，broker 确认（publisher confirm）尚未接入。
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
     * 投递消息并按投递结果记录发送状态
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
