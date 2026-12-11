package com.tbs.broadcast.publisher.impl;

import com.tbs.broadcast.publisher.IPublisherIdentity;

import java.io.Serializable;

/**
 * 简单发布者身份引用
 * <p>
 * 仅携带发布者标识的轻量身份对象，用于表示"来自其他节点、本节点不存在对应 Bean"的发布者。
 * 由分布式桥接器在还原发布结果时使用，避免为取一个标识而反查本地 Spring 容器。
 * </p>
 *
 * @author abstergo
 * @see IPublisherIdentity 发布者身份契约
 */
public class SimplePublisherRef implements IPublisherIdentity, Serializable {

	private static final long serialVersionUID = 1L;

	/**
	 * 发布者唯一标识
	 */
	private String publisherId;

	/**
	 * 默认构造函数（仅用于框架反序列化等场景）
	 */
	public SimplePublisherRef() {
	}

	/**
	 * 构造函数
	 *
	 * @param publisherId 发布者唯一标识
	 */
	public SimplePublisherRef(String publisherId) {
		this.publisherId = publisherId;
	}

	@Override
	public String getPublisherId() {
		return publisherId;
	}

	@Override
	public String toString() {
		return "SimplePublisherRef{publisherId=" + publisherId + "}";
	}
}
