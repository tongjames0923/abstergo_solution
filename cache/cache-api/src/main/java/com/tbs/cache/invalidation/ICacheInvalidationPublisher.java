package com.tbs.cache.invalidation;

/**
 * 缓存失效广播SPI
 * <p>
 * 由具体中间件实现（如 Redis Pub/Sub），把本进程的缓存清除动作通知给其他服务实例。
 * 未配置实现时容器中没有该Bean，发布端自动退化为本地清除。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface ICacheInvalidationPublisher {

    /**
     * 广播缓存失效事件
     *
     * @param event 失效事件
     */
    void publish(CacheInvalidationEvent event);
}
