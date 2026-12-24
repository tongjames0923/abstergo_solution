package com.tbs.broadcast.publisher;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.IEvent;

/**
 * 发布结果接口
 * <p>
 * 事件从发布到分发的载体，只描述"哪条事件、谁发布的、怎么处理"三项事实。
 * 本接口刻意不包含事件状态、处理结果与异常字段：广播不做状态跟踪与重试，
 * 同一事件会分发给所有匹配的订阅者，处理成败与幂等由各订阅者自行保证。
 * </p>
 *
 * @author abstergo
 */
public interface IPublishResult {

	/**
	 * 获取事件对象
	 * <p>
	 * 返回与该发布结果相关联的事件对象，包含事件的具体数据和信息
	 *
	 * @return 事件对象
	 */
	IEvent getEvent();

	/**
	 * 获取事件发布者身份
	 * <p>
	 * 返回发布该事件的主体标识，本地发布时为发布者实例本身，跨节点接收时为仅携带标识的
	 * {@link com.tbs.broadcast.publisher.impl.SimplePublisherRef}，不触达 Spring 容器
	 *
	 * @return 事件发布者身份，不能为null
	 * @see IPublisherIdentity 发布者身份契约
	 */
	IPublisherIdentity getPublisherIdentity();

	/**
	 * 获取事件发布者标识
	 * <p>
	 * 纯数据读取，等价于 {@code getPublisherIdentity().getPublisherId()}，供桥接与日志等场景使用
	 *
	 * @return 发布者唯一标识
	 */
	String getPublisherId();

	/**
	 * 获取事件发布者
	 * <p>
	 * 仅当发布者身份本身就是本地的 {@link IPublisher} 实例时返回该实例，跨节点接收的事件返回null，
	 * 因为此时本节点并不存在对应的发布者 Bean
	 *
	 * @return 本地发布者实例，跨节点事件或身份非发布者时返回null
	 * @deprecated 自 1.8 起废弃，计划在下个大版本移除。身份字段已可纯数据获取，请改用 {@link #getPublisherIdentity()} 或 {@link #getPublisherId()}
	 */
	@Deprecated(since = "1.8", forRemoval = true)
	default IPublisher getPublisher() {
		IPublisherIdentity identity = getPublisherIdentity();
		return identity instanceof IPublisher publisher ? publisher : null;
	}

	/**
	 * 获取事件处理模式
	 * <p>
	 * 返回该事件的处理模式，可以是同步(SYNC)或异步(ASYNC)
	 *
	 * @return 事件处理模式
	 */
	HandleMode getHandleMode();

}
