package com.tbs.cache.invalidation;

import com.tbs.broadcast.event.IEvent;
import com.tbs.broadcast.publisher.IPublisherIdentity;
import com.tbs.broadcast.subscriber.AbstractSubscriber;
import com.tbs.cache.ICacheListenner;
import com.tbs.cache.integration.AbstractTtlAdaptCacheMananger;
import com.tbs.cache.integration.AbstractTtlCache;
import com.tbs.common.data.ITransformer;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.common.util.helper.FeatureWrapperHelper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * 缓存事件监听器
 * <p>
 * 提供缓存失效事件监听，用于本地缓存失效；同时作为缓存监听器（{@link ICacheListenner}）的统一派发入口，
 * 本地回调与事件回调均经 {@link #foreachListener(Cache, Consumer)} 派发，保证 {@code support} 过滤与异常隔离语义一致。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
@Slf4j
public class CacheEventListenner extends AbstractSubscriber {
    public static final String CACHE_EVENT_LISTENER_ID = "cache-event-listener";

    /**
     * 按缓存名称缓存通过 {@code support} 过滤的监听器列表
     */
    private final ConcurrentMap<String, List<ICacheListenner>> availableListeners = new ConcurrentHashMap<>();

    @Resource
    AbstractTtlAdaptCacheMananger cacheManager;

    /**
     * 公共默认序列化入口，按 Bean 名称注入以避开其它业务 ITransformer 实现
     */
    @Resource(name = "jsonTransformer")
    private ITransformer<Object> transformer;

    /**
     * 向缓存监听器派发回调，单个监听器异常被隔离，不影响其余监听器
     *
     * @param cache  缓存实例，为 null 时不过滤 support
     * @param action 要派发的回调
     */
    public void foreachListener(Cache cache, Consumer<ICacheListenner> action) {
        getAvailableListeners(cache).forEach(listener -> {
            try {
                action.accept(listener);
            } catch (Exception e) {
                log.error("cache listener error", e);
            }
        });
    }

    /**
     * 获取缓存支持的监听器列表
     *
     * @param cache 缓存实例
     * @return 通过 {@code support} 过滤的监听器列表
     */
    private List<ICacheListenner> getAvailableListeners(Cache cache) {
        if (cache == null) {
            return allListeners();
        }
        return availableListeners.computeIfAbsent(cache.getName(),
            name -> allListeners().stream().filter(listener -> listener.support(cache))
                .collect(Collectors.toList()));
    }

    /**
     * 获取 Spring 容器中的全部缓存监听器
     *
     * @return 全部缓存监听器
     */
    private List<ICacheListenner> allListeners() {
        return SpringUtil.getBeansOfType(ICacheListenner.class).values().stream().collect(Collectors.toList());
    }

    @Override
    public String getSubscriberId() {
        return CACHE_EVENT_LISTENER_ID;
    }

    @Override
    public boolean supportEvent(String eventId, String eventName) {
        return CacheOperateEvent.EVENT_NAME.equals(eventName);
    }

    @Override
    public boolean supportPublisher(IPublisherIdentity publisher) {
        return true;
    }

    /**
     * 处理缓存操作事件
     *
     * @param event     接收到的事件
     * @param publisher 事件发布者身份
     * @return 处理结果状态码
     */
    @Override
    protected int onReceive(IEvent event, IPublisherIdentity publisher) {
        if (event.getEventData() == null) {
            log.error("eventData is null, event:{}", event);
            return RECEIVE_FAILED;
        }
        CacheOperateEvent cacheOperateEvent = transformer.reverseTransform(event.getEventData(), CacheOperateEvent.class);
        if (cacheOperateEvent == null) {
            log.error("cacheOperateEvent is null, event:{}", event);
            return RECEIVE_FAILED;
        }
        CacheOperateType operateType = cacheOperateEvent.getOperateType();
        if (operateType == null) {
            log.error("cacheOperateEvent operateType is null, event:{}", event);
            return RECEIVE_FAILED;
        }
        if (operateType != CacheOperateType.CLEAR_ALL && StrUtil.isEmpty(cacheOperateEvent.getCacheName())) {
            log.error("cacheOperateEvent cacheName is empty, event:{}", event);
            return RECEIVE_FAILED;
        }
        var cache = operateType == CacheOperateType.CLEAR_ALL ? null
            : cacheManager.getCache(cacheOperateEvent.getCacheName());
        switch (operateType) {
            case CLEAR_ALL -> {
                clearAllCaches(cacheOperateEvent.getCacheNames());
                log.warn("clear all cache success, event:{}", event);
                return RECEIVE_SUCCESS;
            }
            case CLEAR -> {
                if (cache != null) {
                    cache.clear();
                    log.warn("clear cache success, event:{}", event);
                    return RECEIVE_SUCCESS;
                }
                log.warn("cache is null can not clear, event:{}", event);
                return RECEIVE_SUCCESS;
            }
            case EVICT -> {
                if (cache != null && Objects.nonNull(cacheOperateEvent.getKey())) {
                    cache.evict(cacheOperateEvent.getKey());
                    log.warn("evict cache success, event:{}", event);
                    return RECEIVE_SUCCESS;
                }
                log.warn("cache is null can not evict, event:{}", event);
                return RECEIVE_SUCCESS;
            }
            case CLEARED -> {
                foreachListener(cache, listener -> listener.onCleared(cacheOperateEvent.getCacheName()));
                log.warn("cleared cache success, event:{}", event);
                return RECEIVE_SUCCESS;
            }
            case EVICTED -> {
                foreachListener(cache, listener -> listener.onEvicted(cacheOperateEvent.getCacheName(),
                    cacheOperateEvent.getKey()));
                log.warn("evicted cache success, event:{}", event);
                return RECEIVE_SUCCESS;
            }
            case PUT -> {
                foreachListener(cache, listener -> listener.onPut(cacheOperateEvent.getCacheName(),
                    cacheOperateEvent.getKey(), cacheOperateEvent.getValue()));
                return RECEIVE_SUCCESS;
            }
            case GET -> {
                foreachListener(cache, listener -> listener.onGet(cacheOperateEvent.getCacheName(),
                    cacheOperateEvent.getKey(), cacheOperateEvent.getValue()));
                return RECEIVE_SUCCESS;
            }
            case EXPIRE -> {
                foreachListener(cache, listener -> listener.calledExpire(cacheOperateEvent.getCacheName(),
                    cacheOperateEvent.getKey(), cacheOperateEvent.getExpireTime()));
                return RECEIVE_SUCCESS;
            }
        }
        return RECEIVE_FAILED;
    }

    /**
     * 清空本节点全部缓存并本地派发监听回调
     * <p>
     * 待清空缓存取事件携带名称与本节点已知缓存名称的并集。逐个缓存的清空走静默路径并本地派发
     * {@code onClear}/{@code onCleared}，不再发布 {@code CLEARED} 事件，避免各节点同时收到全局清空请求后
     * 重复广播形成事件风暴。单个缓存处理失败只记录日志，不影响其余缓存。
     * </p>
     *
     * @param eventCacheNames 事件携带的缓存名称集合，可为 null
     */
    private void clearAllCaches(Collection<String> eventCacheNames) {
        Set<String> cacheNames = new LinkedHashSet<>();
        if (eventCacheNames != null) {
            cacheNames.addAll(eventCacheNames);
        }
        cacheNames.addAll(cacheManager.getCacheNames());
        for (String cacheName : cacheNames) {
            if (StrUtil.isBlank(cacheName)) {
                continue;
            }
            clearCacheLocally(cacheName);
        }
    }

    /**
     * 静默清空单个缓存并本地派发清空监听回调
     *
     * @param cacheName 缓存名称
     */
    private void clearCacheLocally(String cacheName) {
        try {
            Cache cache = cacheManager.getCache(cacheName);
            if (cache == null) {
                log.warn("cache is null can not clear all, cacheName:{}", cacheName);
                return;
            }
            String actualName = cache.getName();
            foreachListener(cache, listener -> listener.onClear(actualName));
            Optional<AbstractTtlCache> ttlCache = FeatureWrapperHelper.unwrap(cache, AbstractTtlCache.class);
            if (ttlCache.isPresent()) {
                ttlCache.get().clearSilently();
            } else {
                cache.clear();
            }
            foreachListener(cache, listener -> listener.onCleared(actualName));
        } catch (Exception e) {
            log.error("clear cache failed during clear all, cacheName:{}", cacheName, e);
        }
    }
}
