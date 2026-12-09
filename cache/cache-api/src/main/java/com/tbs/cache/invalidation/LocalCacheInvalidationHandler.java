package com.tbs.cache.invalidation;

import com.tbs.cache.IMultiLevelSupport;
import com.tbs.cache.integration.AbstractTtlAdaptCacheMananger;
import com.tbs.cache.integration.AbstractTtlCache;
import com.tbs.common.util.helper.FeatureWrapperHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cache.Cache;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * 本地缓存失效处理器
 * <p>
 * 收到其他服务发布的失效事件后，只清除本进程内的缓存副本：
 * 多级缓存仅清除第一层（进程内 L1），共享层由发布方清除一次；单级缓存则清除本进程解析到的缓存实例。
 * 全程走静默清除，不触发监听器，避免事件在集群内循环传播。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "tbs.cache.invalidation", name = "enabled", havingValue = "true")
public class LocalCacheInvalidationHandler implements ICacheInvalidationHandler {

    @Lazy
    @Resource
    private AbstractTtlAdaptCacheMananger cacheManager;

    @Override
    public void handle(CacheInvalidationEvent event) {
        Cache cache = cacheManager.getCache(event.getCacheName());
        if (cache == null) {
            log.warn("收到缓存失效事件但本地未装配该缓存: cacheName={}", event.getCacheName());
            return;
        }
        Optional<java.io.Serializable> key = event.decodeKey();
        if (event.getKey() != null && key.isEmpty()) {
            log.error("缓存失效事件键解码失败，跳过该事件: cacheName={}", event.getCacheName());
            return;
        }
        if (cache instanceof IMultiLevelSupport multiLevel) {
            List<Cache> levels = multiLevel.getLevels();
            if (levels.isEmpty()) {
                return;
            }
            evictSilently(levels.get(0), key.orElse(null));
            return;
        }
        evictSilently(cache, key.orElse(null));
    }

    /**
     * 静默清除指定缓存实例
     *
     * @param cache 缓存实例
     * @param key   缓存键，null 表示整缓存
     */
    private void evictSilently(Cache cache, java.io.Serializable key) {
        Optional<AbstractTtlCache> ttlCache = FeatureWrapperHelper.unwrap(cache, AbstractTtlCache.class);
        if (ttlCache.isPresent()) {
            if (key == null) {
                ttlCache.get().clearSilently();
            } else {
                ttlCache.get().evictSilently(key);
            }
            return;
        }
        if (key == null) {
            cache.clear();
        } else {
            cache.evict(key);
        }
    }
}
