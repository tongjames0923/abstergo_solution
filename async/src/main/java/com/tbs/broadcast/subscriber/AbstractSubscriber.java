package com.tbs.broadcast.subscriber;

import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.IPublishResult;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.thread.IThreadPoolManager;
import com.tbs.thread.impl.SimpleThreadRequest;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 抽象订阅者类
 * <p>
 * 定义了订阅者的基本行为和框架，具体订阅者应继承此类并实现相关抽象方法。 提供了同步和异步事件处理机制，
 * 处理结果仅用于日志记录，框架不维护事件状态、不做重试，幂等由订阅者自行保证。
 *
 * @author abstergo
 */
public abstract class AbstractSubscriber {

	/**
	 * 日志记录器
	 */
	private static final Logger logger = LoggerFactory.getLogger(AbstractSubscriber.class);

	/**
	 * 线程池管理器，用于异步处理事件
	 */
	@Resource
	IThreadPoolManager threadPoolManager;

	/**
	 * 事件处理成功状态码
	 */
	public static final int RECEIVE_SUCCESS = 1;

	/**
	 * 事件处理失败状态码
	 */
	public static final int RECEIVE_FAILED = 0;

	/**
	 * 事件处理需要重试状态码
	 */
	public static final int RECEIVE_RETRY = -1;

	/**
	 * 获取订阅者ID
	 * <p>
	 * 每个订阅者都需要有一个唯一的ID用于标识
	 *
	 * @return 订阅者ID字符串
	 */
	public abstract String getSubscriberId();

	/**
	 * 判断是否支持指定的事件
	 * <p>
	 * 根据事件ID和事件名称判断当前订阅者是否对该事件感兴趣
	 *
	 * @param eventId   事件ID
	 * @param eventName 事件名称
	 * @return 如果支持该事件返回true，否则返回false
	 */
	public abstract boolean supportEvent(String eventId, String eventName);

	/**
	 * 判断是否支持指定的发布者
	 * <p>
	 * 依据发布者身份（标识）判断是否接收其发布的事件，本地与跨节点事件一视同仁，
	 * 不得依赖本地容器是否存在对应的发布者 Bean
	 *
	 * @param publisher 事件发布者身份
	 * @return 如果支持该发布者返回true，否则返回false
	 */
	public abstract boolean supportPublisher(IPublisherIdentity publisher);

	/**
	 * 处理接收到的事件
	 * <p>
	 * 子类需要实现此方法来处理具体的事件逻辑
	 *
	 * @param event     接收到的事件对象
	 * @param publisher 事件发布者身份
	 * @return 处理结果状态码: {@link #RECEIVE_SUCCESS}表示处理成功,
	 *         {@link #RECEIVE_FAILED}表示处理失败, {@link #RECEIVE_RETRY}表示需要重试
	 */
	protected abstract int onReceive(IEvent event, IPublisherIdentity publisher);

	/**
	 * 接收并处理事件
	 * <p>
	 * 只负责调用子类的处理逻辑并对结果做日志记录：框架不维护事件状态、不做重试，
	 * 处理成败与幂等由订阅者自行负责；订阅者抛出的异常在此隔离，不影响同一事件分发给其它订阅者
	 *
	 * @param event 事件发布结果对象，包含事件和发布者信息
	 */
	public void receive(IPublishResult event) {
		try {
			int result = onReceive(event.getEvent(), event.getPublisherIdentity());
			if (result != RECEIVE_SUCCESS) {
				logger.warn("订阅者{}处理事件{}返回{}，框架不跟踪处理结果，请由订阅者自行重试", getSubscriberId(),
						event.getEvent().getEventId(), result);
			}
		} catch (Exception e) {
			logger.error("订阅者{}处理事件{}异常，框架不重试，请由订阅者自行保证幂等", getSubscriberId(),
					event.getEvent().getEventId(), e);
		}
	}

	/**
	 * 异步接收并处理事件
	 * <p>
	 * 将事件处理任务提交到线程池中异步执行，避免阻塞主线程
	 *
	 * @param event     事件发布结果对象
	 * @param publisher 事件发布者身份
	 */
	public void receiveAsync(IPublishResult event, IPublisherIdentity publisher) {
		threadPoolManager.submit(SimpleThreadRequest.Builder.create("AbstractSubscriber-" + getSubscriberId(), () -> {
			receive(event);
		}).build(), null);
	}
}
