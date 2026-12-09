package com.tbs.cache.invalidation;

/**
 * 缓存失效事件处理器
 * <p>
 * 接收端实现：收到其他服务发布的失效事件后，清除本进程内的缓存副本。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface ICacheInvalidationHandler {

    /**
     * 处理缓存失效事件
     *
     * @param event 失效事件
     */
    void handle(CacheInvalidationEvent event);
}
