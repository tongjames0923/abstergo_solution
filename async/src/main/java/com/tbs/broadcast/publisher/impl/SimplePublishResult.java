package com.tbs.broadcast.publisher.impl;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.IPublishResult;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.common.error.AssertUtil;

/**
 * 简单发布结果实现类
 * <p>
 * 事件发布结果的默认实现，只承载"事件 + 发布者身份 + 处理模式"三项事实，
 * 不维护事件状态、不感知 Spring 容器，也不含任何可变状态。
 * 处理成败与幂等由订阅者自行记录，本类不做任何状态跟踪。
 * </p>
 *
 * @author tongj
 * @see IPublishResult 发布结果契约
 */
public class SimplePublishResult implements IPublishResult {

	/**
	 * 事件对象
	 */
	private IEvent event;

	/**
	 * 发布者身份，本地发布时为发布者实例，跨节点接收时为仅携带标识的身份引用
	 */
	private IPublisherIdentity publisherIdentity;

	/**
	 * 事件处理模式（同步或异步）
	 */
	private HandleMode handleMode;

	/**
	 * 构造函数
	 *
	 * @param event             事件对象，不能为null
	 * @param publisherIdentity 发布者身份，不能为null
	 * @param handleMode        处理模式（同步或异步），不能为null
	 * @throws IllegalArgumentException 当event、publisherIdentity或handleMode为null时抛出
	 */
	public SimplePublishResult(IEvent event, IPublisherIdentity publisherIdentity, HandleMode handleMode) {
		AssertUtil.notNull(event, "event can not be null");
		AssertUtil.notNull(publisherIdentity, "publisher can not be null");
		AssertUtil.notNull(handleMode, "handleMode can not be null");
		this.event = event;
		this.publisherIdentity = publisherIdentity;
		this.handleMode = handleMode;
	}

	/**
	 * 构造函数（仅携带发布者标识的场景，如跨节点还原）
	 *
	 * @param event       事件对象，不能为null
	 * @param publisherId 发布者唯一标识，不能为空
	 * @param handleMode  处理模式（同步或异步），不能为null
	 * @throws IllegalArgumentException 当event、publisherId或handleMode为null或空时抛出
	 */
	public SimplePublishResult(IEvent event, String publisherId, HandleMode handleMode) {
		this(event, publisherRef(publisherId), handleMode);
	}

	/**
	 * 构建仅携带标识的发布者身份，用于跨节点还原发布结果
	 *
	 * @param publisherId 发布者唯一标识，不能为空
	 * @return 发布者身份
	 * @throws IllegalArgumentException 当publisherId为空时抛出
	 */
	private static IPublisherIdentity publisherRef(String publisherId) {
		AssertUtil.hasText(publisherId, "publisher can not be null");
		return new SimplePublisherRef(publisherId);
	}

	@Override
	public IEvent getEvent() {
		return event;
	}

	@Override
	public IPublisherIdentity getPublisherIdentity() {
		return publisherIdentity;
	}

	@Override
	public String getPublisherId() {
		return publisherIdentity == null ? null : publisherIdentity.getPublisherId();
	}

	@Override
	public HandleMode getHandleMode() {
		return handleMode;
	}
}
