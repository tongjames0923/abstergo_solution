package com.tbs.broadcast.publisher;

/**
 * 发布者身份契约
 * <p>
 * 事件在跨节点传递时只能携带"谁发布的"这一纯数据信息，接收方不保证存在同名的发布者 Bean，
 * 因此订阅过滤与处理回调统一面向本接口，而非 {@link IPublisher} 实例：
 * 本地事件的身份即发布者 Bean 自身，跨节点事件的身份由 {@link com.tbs.broadcast.publisher.impl.SimplePublisherRef} 承载。
 * </p>
 *
 * @author abstergo
 * @see IPublisher 发布者接口
 */
public interface IPublisherIdentity {

	/**
	 * 获取发布者唯一标识
	 * <p>
	 * 该标识由发布方给出，接收方仅作为数据使用，不依赖本地容器是否存在同 ID 的发布者。
	 * </p>
	 *
	 * @return 发布者唯一标识
	 */
	String getPublisherId();
}
