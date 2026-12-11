package com.tbs.broadcast.bus.impl;

import com.tbs.broadcast.bus.AbstractEventBus;
import com.tbs.broadcast.bus.AbstractSemaphoreEventBus;
import com.tbs.broadcast.bus.IDistributedBusSupport;
import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.IPublishResult;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.common.util.framework.SpringUtil;

import java.util.Comparator;
import java.util.Optional;
import java.util.PriorityQueue;
import java.util.Queue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * 简单事件总线实现类
 * <p>
 * 该类是AbstractSemaphoreEventBus的具体实现，提供了基于优先级队列的事件总线功能。 使用PriorityQueue作为事件队列，
 * 出队顺序规则为：先按事件优先级**升序**（数值小者先出队），同优先级再按**入队先后（FIFO）**。
 * 继承自AbstractSemaphoreEventBus，使用信号量机制实现线程间的同步。
 * </p>
 *
 * @author abstergo
 * @see AbstractSemaphoreEventBus 基于信号量的抽象事件总线
 * @see IPublishResult 事件发布结果接口
 * @see PriorityQueue 优先级队列实现
 */
public class SimpleEventBus extends AbstractSemaphoreEventBus {

	private Optional<IDistributedBusSupport> distributedBusSupport;

	/**
	 * 入队序号，保证同优先级事件按入队先后出队（PriorityQueue 本身不稳定）
	 */
	private final AtomicLong enqueueSequence = new AtomicLong();

	/**
	 * 事件优先级队列
	 * <p>
	 * 使用PriorityQueue实现，比较器先按 {@link IEvent#getEventPriority()} 升序，再按入队序号升序，
	 * 因此数值小的优先、同优先级先进先出。队列中的元素为内部包装对象，出队后还原为入队时的发布结果。
	 * 依赖Spring单例保证只有一个实例。
	 * </p>
	 *
	 * @see IPublishResult 事件发布结果接口
	 * @see Comparator 比较器接口
	 */
	private final PriorityQueue<IPublishResult> queue = new PriorityQueue<>(
			Comparator.comparingInt((IPublishResult result) -> result.getEvent().getEventPriority())
					.thenComparingLong(SimpleEventBus::sequenceOf));

	/**
	 * 获取事件队列
	 * <p>
	 * 实现AbstractEventBus抽象方法，返回用于存储事件的优先级队列实例。
	 * 所有继承自AbstractEventBus的方法都会通过此方法访问事件队列。
	 *
	 * @return 事件优先级队列实例
	 * @see AbstractEventBus#getQueue() 抽象事件总线的获取队列方法
	 * @see Queue 队列接口
	 * @see PriorityQueue 优先级队列实现
	 */
	@Override
	protected Queue<IPublishResult> getQueue() {
		return queue;
	}

	/**
	 * 入队前为事件附加入队序号
	 *
	 * @param publishResult 待入队的事件发布结果
	 * @return 携带入队序号的队列元素
	 * @see AbstractEventBus#inqueueEvent(IPublishResult) 事件入队方法
	 */
	@Override
	protected IPublishResult prepareEnqueue(IPublishResult publishResult) {
		return new OrderedEvent(publishResult, enqueueSequence.incrementAndGet());
	}

	/**
	 * 出队后去掉序号的包装，返回入队时的发布结果
	 *
	 * @param event 队列中取出的事件元素
	 * @return 入队时的发布结果
	 * @see AbstractEventBus#nextUnhandledEvent(java.time.Duration) 获取未处理事件方法
	 */
	@Override
	protected IPublishResult afterDequeue(IPublishResult event) {
		return ((OrderedEvent) event).delegate;
	}

	/**
	 * 读取队列元素的入队序号
	 *
	 * @param result 队列元素
	 * @return 入队序号
	 */
	private static long sequenceOf(IPublishResult result) {
		return ((OrderedEvent) result).sequence;
	}

	@Override
	public Optional<IDistributedBusSupport> getDistributedBusSupport() {
		if (distributedBusSupport == null) {
			synchronized (this) {
				if (distributedBusSupport == null) {
					distributedBusSupport = SpringUtil.getBeanOptional(IDistributedBusSupport.class);
				}
			}
		}
		return distributedBusSupport;
	}

	/**
	 * 队列元素：发布结果 + 入队序号
	 * <p>
	 * 仅用于在优先级队列中提供稳定的出队次序，出队时会被还原为原始发布结果，
	 * 不向订阅者暴露队列内部信息。
	 * </p>
	 */
	private static final class OrderedEvent implements IPublishResult {

		/**
		 * 原始发布结果
		 */
		private final IPublishResult delegate;

		/**
		 * 入队序号
		 */
		private final long sequence;

		/**
		 * 构造函数
		 *
		 * @param delegate 原始发布结果
		 * @param sequence 入队序号
		 */
		private OrderedEvent(IPublishResult delegate, long sequence) {
			this.delegate = delegate;
			this.sequence = sequence;
		}

		@Override
		public IEvent getEvent() {
			return delegate.getEvent();
		}

		@Override
		public IPublisherIdentity getPublisherIdentity() {
			return delegate.getPublisherIdentity();
		}

		@Override
		public String getPublisherId() {
			return delegate.getPublisherId();
		}

		@Override
		public HandleMode getHandleMode() {
			return delegate.getHandleMode();
		}
	}
}
