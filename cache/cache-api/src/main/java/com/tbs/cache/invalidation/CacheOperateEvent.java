package com.tbs.cache.invalidation;

import lombok.Data;

import java.io.Serializable;
import java.util.List;

/**
 * 操作缓存事件
 * <p>
 * 用于记录缓存操作日志，可用于监控和报警。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
public class CacheOperateEvent implements Serializable {
    private static final long serialVersionUID = 1L;

    public static final String EVENT_NAME = "cache-operate-event";

    /**
     * 源节点标识
     */
    private String sourceId;

    /**
     * 缓存名称
     */
    private String cacheName;

    /**
     * 缓存名称集合，CLEAR_ALL 请求携带需要清空的缓存名称
     */
    private List<String> cacheNames;

    /**
     * 缓存键
     */
    private Object key;

    /**
     * 缓存值，PUT/GET 通知携带
     */
    private Object value;

    /**
     * 过期时间，EXPIRE 通知携带
     */
    private java.util.Date expireTime;

    /**
     * 缓存操作类型
     *
     * @see com.tbs.cache.invalidation.CacheOperateType
     */
    private CacheOperateType operateType;

}
