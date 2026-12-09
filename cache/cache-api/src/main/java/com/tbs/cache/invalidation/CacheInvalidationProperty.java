package com.tbs.cache.invalidation;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 跨服务缓存失效配置属性
 * <p>
 * 通过 {@code tbs.cache.invalidation} 前缀绑定。默认关闭，引入 Redis 实现后需显式开启。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@ConfigurationProperties("tbs.cache.invalidation")
public class CacheInvalidationProperty {

    /**
     * 是否启用跨服务缓存失效广播
     */
    private boolean enabled = false;

    /**
     * 广播频道名称
     */
    private String channel = "tbs.cache.invalidation";
}
