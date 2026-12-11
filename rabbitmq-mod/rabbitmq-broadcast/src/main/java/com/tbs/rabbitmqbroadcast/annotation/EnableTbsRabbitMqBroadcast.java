package com.tbs.rabbitmqbroadcast.annotation;

import com.tbs.rabbitmqbroadcast.config.RabbitMqBroadcastAutoRegister;
import org.springframework.context.annotation.Import;

import java.lang.annotation.*;

/**
 * 启用 RabbitMQ 分布式事件广播能力
 * <p>
 * 在启动类标注本注解后自动装配 {@code SimpleRabbitMqSupport} 及广播负载的 MQ v2 协作链路。
 * 与 Redis 广播同时标注时，Redis 支持以 {@code @Primary} 优先被事件总线选中。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Import(RabbitMqBroadcastAutoRegister.class)
@Retention(RetentionPolicy.RUNTIME)
@Inherited
@Target(ElementType.TYPE)
public @interface EnableTbsRabbitMqBroadcast {
}
