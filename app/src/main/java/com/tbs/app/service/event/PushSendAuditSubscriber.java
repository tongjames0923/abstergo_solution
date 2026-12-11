package com.tbs.app.service.event;

import com.tbs.app.service.impl.push.PushSentEvent;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.broadcast.subscriber.AbstractSubscriber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * 推送发送完成事件审计订阅者（广播试点）
 * <p>
 * 只写审计日志，重复消费同一条事件只是重复写日志，天然幂等
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
public class PushSendAuditSubscriber extends AbstractSubscriber {

	/**
	 * 日志记录器
	 */
	private static final Logger logger = LoggerFactory.getLogger(PushSendAuditSubscriber.class);

	@Override
	public String getSubscriberId() {
		return "push-send-audit-subscriber";
	}

	@Override
	public boolean supportEvent(String eventId, String eventName) {
		return PushSentEvent.EVENT_NAME.equals(eventName);
	}

	@Override
	public boolean supportPublisher(IPublisherIdentity publisher) {
		return true;
	}

	/**
	 * 记录推送审计日志
	 *
	 * @param event     推送发送完成事件
	 * @param publisher 事件发布者身份
	 * @return 处理结果状态码
	 */
	@Override
	protected int onReceive(IEvent event, IPublisherIdentity publisher) {
		PushSentEvent.Payload payload = (PushSentEvent.Payload) ((SimpleEvent) event).getDeserializedData();
		logger.info("[广播试点]推送审计 messageId={} topic={} msgType={} receiverCount={} signalCount={}",
			payload.getMessageId(), payload.getTopic(), payload.getMsgType(), payload.getReceiverCount(),
			payload.getSignalCount());
		return RECEIVE_SUCCESS;
	}
}
