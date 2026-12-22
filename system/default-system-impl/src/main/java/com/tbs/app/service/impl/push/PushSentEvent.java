package com.tbs.app.service.impl.push;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import com.tbs.broadcast.event.impl.SimpleEvent;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.util.Date;

/**
 * 推送发送完成事件
 * <p>
 * 事务提交、信令发布之后发布的旁路事件，仅用于审计/指标等副作用订阅者，
 * 不参与发送回执与业务事务，事件丢失不影响推送成功语义。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@JsonAutoDetect(fieldVisibility = JsonAutoDetect.Visibility.ANY, getterVisibility = JsonAutoDetect.Visibility.NONE,
	isGetterVisibility = JsonAutoDetect.Visibility.NONE, setterVisibility = JsonAutoDetect.Visibility.NONE)
public class PushSentEvent extends SimpleEvent {

	private static final long serialVersionUID = 1L;

	/**
	 * 事件名称，订阅者一律按此名称过滤
	 */
	public static final String EVENT_NAME = "push-sent-event";

	/**
	 * 默认构造函数，供事件反序列化还原使用
	 */
	public PushSentEvent() {
		super();
	}

	/**
	 * 构造函数
	 *
	 * @param payload 事件载荷，不能为null
	 */
	public PushSentEvent(Payload payload) {
		super("push-sent-" + payload.getMessageId(), EVENT_NAME);
		setDataForSerialization(payload);
	}

	/**
	 * 推送发送完成事件载荷
	 */
	@Data
	@AllArgsConstructor
	@NoArgsConstructor
	public static class Payload implements Serializable {

		private static final long serialVersionUID = 1L;

		/**
		 * 消息ID（主表自增主键）
		 */
		private Long messageId;

		/**
		 * 实际投递主题
		 */
		private String topic;

		/**
		 * 消息类型
		 */
		private String msgType;

		/**
		 * fan-out 落库行数
		 */
		private Integer receiverCount;

		/**
		 * 信令发布数
		 */
		private Integer signalCount;

		/**
		 * 发送时间
		 */
		private Date sendAt;
	}
}
