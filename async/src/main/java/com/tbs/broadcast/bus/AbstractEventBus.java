package com.tbs.broadcast.bus;

import com.tbs.broadcast.publisher.IPublishResult;
import com.tbs.common.error.AssertUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;

/**
 * 抽象事件总线实现类
 * <p>
 * 该类是事件总线的基础实现，提供事件入队、出队和队列访问的通用逻辑，具体队列由子类决定。
 * 队列访问统一由一把进程内重入锁保护，锁随实例创建即就绪，不依赖任何启动阶段；
 * 唤醒机制由子类的 {@link #signalInQueue()} 与 {@link #awaitQueue(long, TimeUnit)} 提供。
 * </p>
 * <p>
 * 本类不维护事件状态、不做重试：事件入队即等待分发给全部匹配的订阅者，
 * 处理成败与幂等由订阅者自行保证。
 * </p>
 *
 * @author tongj
 * @see IEventBus 事件总线接口
 * @see IPublishResult 事件发布结果接口
 */
public abstract class AbstractEventBus<T> implements IEventBus {

	/**
	 * 日志记录器，用于记录事件总线的操作日志
	 */
	private static final Logger logger = LoggerFactory.getLogger(AbstractEventBus.class);

	/**
	 * 队列访问锁，固定为本进程内的重入锁，不参与分布式锁替换
	 */
	private final ReentrantLock queueLock = new ReentrantLock();

	/**
	 * 获取事件队列
	 * <p>
	 * 返回用于存储事件发布结果的队列实例，具体的队列实现由子类决定， 可以是普通队列、优先级队列或其他自定义队列实现。
	 *
	 * @return 事件队列实例
	 * @see Queue 队列接口
	 * @see IPublishResult 事件发布结果接口
	 */
	protected abstract Queue<IPublishResult> getQueue();

	/**
	 * 发送队列信号
	 * <p>
	 * 当有新事件入队时调用此方法通知等待事件的线程。具体的信号机制由子类实现， 可以是信号量、条件变量或其他同步机制。
	 *
	 * @see #inqueueEvent(IPublishResult) 事件入队方法
	 */
	protected abstract void signalInQueue();

	/**
	 * 等待队列条件满足
	 * <p>
	 * 当需要获取事件但队列为空时调用此方法等待新事件的到来。具体的等待机制由子类实现， 可以是信号量、条件变量或其他同步机制。
	 *
	 * @param timeout 等待超时时间
	 * @param unit    超时时间单位
	 * @return 如果在超时时间内条件满足返回true，否则返回false
	 * @throws InterruptedException 如果等待过程中线程被中断则抛出该异常
	 * @see #nextUnhandledEvent(Duration) 获取未处理事件方法
	 * @see TimeUnit 时间单位枚举
	 */
	protected abstract boolean awaitQueue(long timeout, TimeUnit unit) throws InterruptedException;

	/**
	 * 入队前转换队列元素
	 * <p>
	 * 默认原样入队，子类可在此附加队列排序所需的附加信息（如入队序号），出队时由 {@link #afterDequeue(IPublishResult)} 还原
	 *
	 * @param publishResult 待入队的发布结果
	 * @return 实际入队的队列元素
	 * @see #afterDequeue(IPublishResult) 出队还原方法
	 */
	protected IPublishResult prepareEnqueue(IPublishResult publishResult) {
		return publishResult;
	}

	/**
	 * 出队后还原队列元素
	 * <p>
	 * 默认原样返回，与 {@link #prepareEnqueue(IPublishResult)} 成对使用
	 *
	 * @param event 队列中取出的事件元素
	 * @return 交给分发器的发布结果
	 * @see #prepareEnqueue(IPublishResult) 入队转换方法
	 */
	protected IPublishResult afterDequeue(IPublishResult event) {
		return event;
	}

	/**
	 * 将事件发布结果添加到队列中
	 * <p>
	 * 实现IEventBus接口的事件入队方法。首先对事件进行前置检查，然后使用锁保护队列操作， 将事件添加到队列中并发送队列信号通知等待的线程。
	 * 存在分布式总线支持时事件交由分布式总线广播，否则进入本地队列。
	 * </p>
	 *
	 * @param publishResult 事件发布结果对象，不能为null
	 * @see IEventBus#inqueueEvent(IPublishResult) 事件总线入队接口方法
	 * @see #preInqueueCheck(IPublishResult) 事件入队前置检查方法
	 * @see #getQueue() 获取队列方法
	 * @see #signalInQueue() 发送队列信号方法
	 */
	@Override
	public void inqueueEvent(IPublishResult publishResult) {
		preInqueueCheck(publishResult);
		queueLock.lock();
		try {
			getDistributedBusSupport().ifPresentOrElse(distributedBusSupport -> {
				distributedBusSupport.broadcastEvent(distributedBusSupport.getDataBridge().bridge(publishResult));
			}, () -> {
				logger.debug("添加事件到队列:{}", publishResult.getEvent().getEventName());
				getQueue().add(prepareEnqueue(publishResult));
				signalInQueue();
			});
		} finally {
			queueLock.unlock();
		}
	}

	@Override
	public Optional<IDistributedBusSupport> getDistributedBusSupport() {
		return Optional.empty();
	}

	/**
	 * 事件入队前置检查
	 * <p>
	 * 对即将入队的事件发布结果进行验证检查，确保发布结果与事件对象均不为null。
	 * </p>
	 *
	 * @param publishResult 事件发布结果对象，不能为null
	 * @throws IllegalArgumentException 当publishResult或event为null时抛出
	 * @see AssertUtil 断言工具类
	 */
	protected static void preInqueueCheck(IPublishResult publishResult) {
		AssertUtil.notNull(publishResult, "publishResult can not be null");
		AssertUtil.notNull(publishResult.getEvent(), "event can not be null");
	}

	/**
	 * 获取下一个未处理的事件
	 * <p>
	 * 实现IEventBus接口的获取未处理事件方法。先从队列中取，取不到则等待新事件到来后重试一次；
	 * 取到的事件不再做任何状态标记，直接交给分发器。
	 * </p>
	 *
	 * @param duration 等待超时时间
	 * @return 事件发布结果对象，如果超时则返回null
	 * @see IEventBus#nextUnhandledEvent(Duration) 事件总线获取未处理事件接口方法
	 * @see #awaitQueue(long, TimeUnit) 等待队列方法
	 * @see #getQueue() 获取队列方法
	 */
	@Override
	public IPublishResult nextUnhandledEvent(Duration duration) {
		IPublishResult result = pollEvent();
		if (result != null) {
			return result;
		}
		logger.debug("等待事件");
		boolean signaled;
		try {
			signaled = awaitQueue(duration.toMillis(), TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			logger.error("条件等待异常", e);
			Thread.currentThread().interrupt();
			return null;
		}
		logger.debug("等待事件结束，是否超时：{}", !signaled);
		return signaled ? pollEvent() : null;
	}

	/**
	 * 从队列中取出一个事件
	 *
	 * @return 事件发布结果对象，队列为空时返回null
	 */
	private IPublishResult pollEvent() {
		queueLock.lock();
		try {
			IPublishResult event = getQueue().poll();
			if (event == null) {
				return null;
			}
			IPublishResult result = afterDequeue(event);
			logger.debug("获取事件:{}", result.getEvent().getEventId());
			return result;
		} finally {
			queueLock.unlock();
		}
	}

	/**
	 * 获取事件队列大小
	 * <p>
	 * 实现IEventBus接口的获取队列大小方法，返回当前事件队列中等待处理的事件数量。
	 *
	 * @return 事件队列中的事件数量
	 * @see IEventBus#getEventQueueSize() 事件总线获取队列大小接口方法
	 * @see #getQueue() 获取队列方法
	 */
	@Override
	public int getEventQueueSize() {
		return getQueue().size();
	}
}
