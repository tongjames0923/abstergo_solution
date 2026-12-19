package com.tbs.redisbroadcast.config;

import com.tbs.broadcast.redis.SimpleRedisEventSupport;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Redis 广播能力装配配置
 * <p>
 * 仅由 {@code @EnableTbsRedisBroadcast} 导入，不进入 Redis 通用包扫描与 async 广播包扫描。
 * 标注后 Redis 支持以 {@code @Primary} 优先于 RabbitMQ 支持被事件总线选中。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Configuration
public class RedisBroadcastConfig {

    /**
     * Redis 事件广播支持：默认开箱实现，宿主可自定义同类型 Bean 覆盖
     *
     * @return Redis 广播支持实例
     */
    @Bean
    @Primary
    public SimpleRedisEventSupport simpleRedisEventSupport() {
        return new SimpleRedisEventSupport();
    }
}
