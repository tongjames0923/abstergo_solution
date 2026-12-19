package com.tbs.broadcast.subscriber;

import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.IPublisherIdentity;

/**
 * 接收处理接口
 * <p>
 * 该接口定义了事件接收和处理的标准方法。实现该接口的类需要提供具体的事件处理逻辑， 并返回相应的处理结果状态码。
 * 框架不维护事件状态、不做重试，返回值仅用于日志与告警，幂等与重试由处理方自行负责。
 *
 * @author tongj
 */
public interface IReceiveHandler {
	/**
	 * 接收并处理事件
	 * <p>
	 * 该方法负责处理从发布者接收到的事件，根据具体的业务逻辑执行相应的操作， 并返回处理结果状态码。返回值仅用于日志记录：
	 * <ul>
	 * <li>1 ({@link AbstractSubscriber#RECEIVE_SUCCESS}) - 处理成功</li>
	 * <li>0 ({@link AbstractSubscriber#RECEIVE_FAILED}) - 处理失败，框架不重试，需处理方自行补偿</li>
	 * <li>-1 ({@link AbstractSubscriber#RECEIVE_RETRY}) - 需要重试，由处理方自行安排</li>
	 * </ul>
	 *
	 * @param event     接收到的事件对象，包含事件的具体数据
	 * @param publisher 事件的发布者身份，可以通过该对象获取发布者标识
	 * @return 事件处理结果状态码： 1表示处理成功， 0表示处理失败， -1表示需要重试
	 * @see AbstractSubscriber
	 */
	int receive(IEvent event, IPublisherIdentity publisher);
}
