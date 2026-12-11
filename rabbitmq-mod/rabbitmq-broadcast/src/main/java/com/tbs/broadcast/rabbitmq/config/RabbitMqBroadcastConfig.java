package com.tbs.broadcast.rabbitmq.config;

import com.tbs.broadcast.rabbitmq.property.RabbitMqProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ广播模块装配配置
 * <p>
 * 显式激活广播链路配置属性类，避免依赖组件扫描注册Property。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(RabbitMqProperty.class)
public class RabbitMqBroadcastConfig {
}
