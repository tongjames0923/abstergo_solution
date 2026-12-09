package com.tbs.cache.invalidation;

import com.tbs.cache.ICacheListenner;
import com.tbs.cache.integration.AbstractTtlAdaptCacheMananger;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.io.Serializable;
import java.util.Date;

/**
 * 跨服务缓存失效发布监听器
 * <p>
 * 只在缓存真正清除完成后的回调上发布事件，确保其他服务收到的失效通知对应已经落地的变更。
 * 多级缓存下层级缓存也会派发监听事件，本监听器只处理缓存管理器暴露的顶层实例，避免一次清除广播多次。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "tbs.cache.invalidation", name = "enabled", havingValue = "true")
public class CacheInvalidationListenner implements ICacheListenner {

    @Autowired
    private ObjectProvider<ICacheInvalidationPublisher> publisherProvider;

    /**
     * 懒注入，避免监听器在缓存管理器装配完成前被实例化而形成构造期循环
     */
    @Lazy
    @Resource
    private AbstractTtlAdaptCacheMananger cacheManager;

    @Override
    public boolean support(Cache cache) {
        return cacheManager.getCache(cache.getName()) == cache;
    }

    @Override
    public void onGet(String cacheName, Object key, Object value) {
    }

    @Override
    public void onPut(String cacheName, Object key, Object value) {
    }

    @Override
    public void onEvict(String cacheName, Object key) {
    }

    @Override
    public void onClear(String cacheName) {
    }

    @Override
    public void calledExpire(String cacheName, Object key, Date expireTime) {
    }

    @Override
    public void onEvicted(String cacheName, Object key) {
        publish(unwarpCacheName(cacheName), key);
    }

    @Override
    public void onCleared(String cacheName) {
        publish(unwarpCacheName(cacheName), null);
    }

    /**
     * 发布失效事件，键不可序列化时退化为整缓存失效，避免遗漏派生缓存
     *
     * @param cacheName 业务缓存名称
     * @param key       缓存键，null 表示整缓存
     */
    private void publish(String cacheName, Object key) {
        ICacheInvalidationPublisher publisher = publisherProvider.getIfAvailable();
        if (publisher == null) {
            return;
        }
        Serializable serializableKey = null;
        if (key != null) {
            if (!(key instanceof Serializable serializable)) {
                log.warn("缓存失效事件键不可序列化，退化为整缓存失效: cacheName={}, keyClass={}", cacheName,
                    key.getClass().getName());
            } else {
                serializableKey = serializable;
            }
        }
        try {
            publisher.publish(CacheInvalidationEvent.of(cacheName, serializableKey, null));
        } catch (Exception e) {
            log.error("缓存失效事件发布失败: cacheName={}", cacheName, e);
        }
    }
}
