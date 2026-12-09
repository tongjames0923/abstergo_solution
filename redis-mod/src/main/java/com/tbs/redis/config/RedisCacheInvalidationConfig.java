package com.tbs.redis.config;

import com.tbs.cache.invalidation.CacheInvalidationProperty;
import com.tbs.cache.invalidation.ICacheInvalidationHandler;
import com.tbs.cache.invalidation.ICacheInvalidationPublisher;
import com.tbs.cache.redis.RedisCacheInvalidationPublisher;
import com.tbs.cache.redis.RedisCacheInvalidationSubscriber;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.UUID;

/**
 * Redis 跨服务缓存失效装配类
 * <p>
 * 由 {@code tbs.cache.invalidation.enabled} 控制，默认关闭。开启后基于 Redisson Pub/Sub
 * 提供失效事件发布与订阅，订阅端交给容器内的 {@link ICacheInvalidationHandler} 处理。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(CacheInvalidationProperty.class)
@ConditionalOnProperty(prefix = "tbs.cache.invalidation", name = "enabled", havingValue = "true")
public class RedisCacheInvalidationConfig {

    /**
     * 当前进程节点标识
     */
    private final String nodeId = UUID.randomUUID().toString();

    /**
     * 创建 Redis 缓存失效发布器
     *
     * @param redissonClient Redisson 客户端
     * @param property       缓存失效配置
     * @return 发布器
     */
    @Bean
    @ConditionalOnMissingBean(ICacheInvalidationPublisher.class)
    public RedisCacheInvalidationPublisher cacheInvalidationPublisher(RedissonClient redissonClient,
        CacheInvalidationProperty property) {
        return new RedisCacheInvalidationPublisher(redissonClient, property.getChannel(), nodeId);
    }

    /**
     * 创建 Redis 缓存失效订阅器
     *
     * @param redissonClient Redisson 客户端
     * @param property       缓存失效配置
     * @param handlers       本地失效处理器集合
     * @return 订阅器
     */
    @Bean
    @ConditionalOnBean(RedisCacheInvalidationPublisher.class)
    public RedisCacheInvalidationSubscriber cacheInvalidationSubscriber(RedissonClient redissonClient,
        CacheInvalidationProperty property, RedisCacheInvalidationPublisher publisher,
        List<ICacheInvalidationHandler> handlers) {
        return new RedisCacheInvalidationSubscriber(redissonClient, property.getChannel(), publisher.getNodeId(),
            handlers);
    }
}
