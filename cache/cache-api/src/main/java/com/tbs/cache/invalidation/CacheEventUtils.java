package com.tbs.cache.invalidation;

import com.tbs.broadcast.enums.HandleMode;
import com.tbs.broadcast.event.impl.SimpleEvent;
import com.tbs.broadcast.publisher.IPublisher;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.common.util.framework.UuidUtil;
import lombok.extern.slf4j.Slf4j;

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
        var publisher = SpringUtil.getBeanOptional(IPublisher.class);
        if (publisher.isPresent()) {
            var body = new SimpleEvent(CacheOperateEvent.EVENT_NAME + UuidUtil.getInstance().getUuidString(),
                CacheOperateEvent.EVENT_NAME);
            body.setDataForSerialization(cacheOperateEvent);
            publisher.get().publish(body, HandleMode.ASYNC);
            return 1;
        }
        {
            return 0;
        }

    }
}
