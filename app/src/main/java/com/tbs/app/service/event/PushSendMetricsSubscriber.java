package com.tbs.app.service.event;

import com.tbs.app.service.impl.push.PushSentEvent;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.broadcast.subscriber.AbstractSubscriber;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicLong;

/**
 * 推送发送完成事件指标订阅者（广播试点）
 * <p>
 * 仅做内存计数与日志，不持久化、不影响业务；广播不保证送达，指标允许少量丢失
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
public class PushSendMetricsSubscriber extends AbstractSubscriber {

	/**
	 * 日志记录器
	 */
	private static final Logger logger = LoggerFactory.getLogger(PushSendMetricsSubscriber.class);

	/**
	 * 试点期累计收到的事件数
	 */
	private static final AtomicLong SENT_COUNT = new AtomicLong();

	@Override
	public String getSubscriberId() {
		return "push-send-metrics-subscriber";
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
	 * 累计发送事件数
	 *
	 * @param event     推送发送完成事件
	 * @param publisher 事件发布者身份
	 * @return 处理结果状态码
	 */
	@Override
	protected int onReceive(IEvent event, IPublisherIdentity publisher) {
		PushSentEvent.Payload payload = (PushSentEvent.Payload) ((SimpleEvent) event).getDeserializedData();
		logger.info("[广播试点]推送指标累计={}, messageId={} receiverCount={}", SENT_COUNT.incrementAndGet(),
			payload.getMessageId(), payload.getReceiverCount());
		return RECEIVE_SUCCESS;
	}
}
