package com.tbs.broadcast.publisher;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.IEvent;

/**
 * 发布者接口
 * <p>
 * 该接口定义了事件发布者的核心功能，包括获取发布者标识、发布事件等操作。 发布者负责将事件发布到事件总线中，支持同步和异步两种发布模式。
 *
 * @author abstergo
 */
public interface IPublisher extends IPublisherIdentity {
	/**
	 * 获取发布者ID
	 * <p>
	 * 每个发布者都有唯一的标识符，用于区分不同的发布者实例
	 * </p>
	 *
	 * @return 发布者唯一标识符
	 * @deprecated 方法名拼写有误，请使用 {@link #getPublisherId()}；发布者身份统一由 {@link IPublisherIdentity} 表达
	 */
	@Deprecated
	String getPushlisherId();

	/**
	 * 获取发布者唯一标识
	 * <p>
	 * 实现 {@link IPublisherIdentity} 的身份契约，默认沿用历史方法的结果，实现类无需改动
	 * </p>
	 *
	 * @return 发布者唯一标识
	 */
	@Override
	default String getPublisherId() {
		return getPushlisherId();
	}

	/**
	 * 发布事件
	 * <p>
	 * 将指定的事件按照指定的处理模式发布到事件总线中
	 *
	 * @param event      要发布的事件对象，不能为null
	 * @param handleMode 事件处理模式，可以是同步(SYNC)或异步(ASYNC)，不能为null
	 * @return 事件发布结果，包含事件处理的相关信息
	 */
	IPublishResult publish(IEvent event, HandleMode handleMode);

	/**
	 * 同步发布事件
	 * <p>
	 * 将指定的事件以同步模式发布到事件总线中。两种模式的发布均只入队后立即返回，
	 * 区别在于订阅者的执行位置：同步模式下由派发线程内联调用订阅者
	 *
	 * @param event 要发布的事件对象，不能为null
	 * @return 事件发布结果，包含事件处理的相关信息
	 */
	default IPublishResult pushlishSync(IEvent event) {
		return publish(event, com.tbs.broadcast.enums.HandleMode.SYNC);
	}

	/**
	 * 异步发布事件
	 * <p>
	 * 将指定的事件以异步模式发布到事件总线中。异步模式下订阅者经线程池执行，不占用派发线程
	 *
	 * @param event 要发布的事件对象，不能为null
	 * @return 事件发布结果，包含事件处理的相关信息
	 */
	default IPublishResult pushlishAsync(IEvent event) {
		return publish(event, HandleMode.ASYNC);
	}

}
