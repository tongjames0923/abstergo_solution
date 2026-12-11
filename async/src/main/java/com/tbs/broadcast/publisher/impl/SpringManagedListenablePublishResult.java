package com.tbs.broadcast.publisher.impl;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.AbstractPublishResult;
import com.tbs.broadcast.publisher.IEventStatusListenner;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.common.util.framework.SpringUtil;

import java.io.Serializable;
import java.util.Collection;

/**
 * Spring管理的可监听发布结果实现类
 * <p>
 * 该类是AbstractPublishResult的具体实现，专门用于Spring环境中。
 * 它通过Spring容器获取事件状态监听器，发布者身份则作为数据随事件携带，不再按 ID 反查容器，
 * 因此跨节点还原的发布结果无需接收方存在同名发布者 Bean。 该类实现了Serializable接口，支持序列化操作。
 * </p>
 *
 * @author tongj
 */
public class SpringManagedListenablePublishResult extends AbstractPublishResult implements Serializable {
	private static final long serialVersionUID = 1L;

	/**
	 * 构造函数
	 *
	 * @param event             事件对象，不能为null
	 * @param publisherIdentity 发布者身份，不能为null
	 * @param handleMode        处理模式（同步或异步），不能为null
	 */
	public SpringManagedListenablePublishResult(IEvent event, IPublisherIdentity publisherIdentity,
			HandleMode handleMode) {
		super(event, publisherIdentity, handleMode);
	}

	/**
	 * 构造函数（仅携带发布者标识的场景，如跨节点还原）
	 *
	 * @param event       事件对象，不能为null
	 * @param publisherId 发布者唯一标识，不能为空
	 * @param handleMode  处理模式（同步或异步），不能为null
	 */
	public SpringManagedListenablePublishResult(IEvent event, String publisherId, HandleMode handleMode) {
		super(event, publisherId, handleMode);
	}

	/**
	 * 默认构造函数
	 */
	public SpringManagedListenablePublishResult() {
		super();
	}

	/**
	 * 获取事件状态监听器集合
	 * <p>
	 * 通过Spring容器获取所有类型为IEventStatusListenner的Bean实例， 当事件状态变更或处理异常时会通知这些监听器。
	 * 监听器属于"本节点的业务关注点"，因此这里查容器是合理的，与发布者身份的跨节点语义不同。
	 *
	 * @return Spring容器中的所有事件状态监听器实例集合
	 */
	@Override
	protected Collection<IEventStatusListenner> getStatusListeners() {
		return SpringUtil.getBeansOfType(IEventStatusListenner.class).values();
	}

}
