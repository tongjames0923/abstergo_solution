package com.tbs.cache.invalidation;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.broadcast.publisher.IPublisher;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.common.util.framework.UuidUtil;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.Collection;

/**
 * 缓存事件工具类
 * <p>
 * 提供缓存事件发布功能，用于本地缓存失效。
 * </p>
 */
@Slf4j
public class CacheEventUtils {
    /**
     * 缓存事件监听器ID
     */
    public static final String CACHE_EVENT_LISTENER_ID = "cache-event-listener";

    /**
     * 发布缓存事件
     *
     * @param sourceId    事件源ID
     * @param cacheName   缓存名称
     * @param key         缓存键
     * @param operateType 缓存操作类型
     * @return 发布结果状态码
     */
    public static int publishCacheEvent(String sourceId, String cacheName, Object key, CacheOperateType operateType) {
        return publishCacheEvent(sourceId, cacheName, key, null, null, operateType);
    }

    /**
     * 发布缓存通知事件，携带缓存值或过期时间
     *
     * @param sourceId    事件源ID
     * @param cacheName   缓存名称
     * @param key         缓存键
     * @param value       缓存值，PUT/GET 通知使用，其余传 null
     * @param expireTime  过期时间，EXPIRE 通知使用，其余传 null
     * @param operateType 缓存操作类型
     * @return 发布结果状态码
     */
    public static int publishCacheEvent(String sourceId, String cacheName, Object key, Object value,
        java.util.Date expireTime, CacheOperateType operateType) {
        CacheOperateEvent cacheOperateEvent = new CacheOperateEvent();
        cacheOperateEvent.setCacheName(cacheName);
        cacheOperateEvent.setKey(key);
        cacheOperateEvent.setValue(value);
        cacheOperateEvent.setExpireTime(expireTime);
        cacheOperateEvent.setOperateType(operateType);
        cacheOperateEvent.setSourceId(sourceId);
        return publish(cacheOperateEvent);
    }

    /**
     * 发布全局清空缓存事件
     * <p>
     * 各节点收到后清空本节点全部缓存；事件同时携带管理端登记的缓存名称，
     * 便于节点清空尚未在本节点创建但可能仍有数据的同名缓存。
     * </p>
     *
     * @param cacheNames 需要清空的缓存名称集合，可为 null
     * @return 发布结果状态码，0 表示事件发布器不可用
     */
    public static int publishClearAllEvent(Collection<String> cacheNames) {
        CacheOperateEvent cacheOperateEvent = new CacheOperateEvent();
        cacheOperateEvent.setSourceId("");
        cacheOperateEvent.setCacheNames(cacheNames == null ? null : new ArrayList<>(cacheNames));
        cacheOperateEvent.setOperateType(CacheOperateType.CLEAR_ALL);
        return publish(cacheOperateEvent);
    }

    /**
     * 发布缓存事件
     *
     * @param cacheOperateEvent 缓存事件
     * @return 发布结果状态码，0 表示事件发布器不可用
     */
    private static int publish(CacheOperateEvent cacheOperateEvent) {
        var publisher = SpringUtil.getBeanOptional(IPublisher.class);
        if (publisher.isPresent()) {
            var body = new SimpleEvent(CacheOperateEvent.EVENT_NAME + UuidUtil.getInstance().getUuidString(),
                CacheOperateEvent.EVENT_NAME);
            body.setDataForSerialization(cacheOperateEvent);
            publisher.get().publish(body, HandleMode.ASYNC);
            return 1;
        }
        return 0;
    }
}
