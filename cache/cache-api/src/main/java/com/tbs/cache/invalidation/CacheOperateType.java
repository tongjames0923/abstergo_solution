package com.tbs.cache.invalidation;

import com.tbs.common.BaseEnum;
import lombok.AllArgsConstructor;
import lombok.Getter;

/**
 * 缓存操作类型
 * <p>
 * EVICT/CLEAR/CLEAR_ALL 表示请求清除或清空缓存，会触发缓存失效事件；
 * EVICTED/CLEARED 表示知悉缓存已清除或清空，不触发失效事件。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Getter
@AllArgsConstructor
public enum CacheOperateType implements BaseEnum<String> {

    /**
     * 请求清除缓存
     */
    EVICT("evict", 1),

    /**
     * 请求清空缓存
     */
    CLEAR("clear", 2),

    /**
     * 知悉缓存已清除，不触发失效事件
     */
    EVICTED("evicted", 3),

    /**
     * 知悉缓存已清空，不触发失效事件
     */
    CLEARED("cleared", 4),

    /**
     * 缓存写入完成，通知监听器
     */
    PUT("put", 5),

    /**
     * 缓存读取，通知监听器
     */
    GET("get", 6),

    /**
     * 缓存过期，通知监听器
     */
    EXPIRE("expire", 7),

    /**
     * 请求清空全部缓存
     */
    CLEAR_ALL("clear_all", 8);

    /**
     * 枚举详情值：操作类型的字符串标识（evict/clear/evicted/cleared/put/get/expire）
     */
    private String value;

    /**
     * 枚举编码：操作类型的数字编码
     */
    private Integer code;
}
