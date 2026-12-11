package com.tbs.redisbroadcast.annotation;

import com.tbs.redisbroadcast.config.RedisBroadcastAutoRegister;
import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/**
 * 启用 Redis 分布式事件广播能力
 * <p>
 * 在启动类标注本注解后自动装配 {@code SimpleRedisEventSupport}，把 async 进程内事件桥接到 Redis Pub/Sub。
 * 与 RabbitMQ 广播同时标注时，Redis 支持以 {@code @Primary} 优先被事件总线选中。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Import(RedisBroadcastAutoRegister.class)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Target(ElementType.TYPE)
public @interface EnableTbsRedisBroadcast {
}
