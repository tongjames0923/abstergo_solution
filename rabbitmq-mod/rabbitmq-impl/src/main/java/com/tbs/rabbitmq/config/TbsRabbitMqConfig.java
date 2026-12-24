package com.tbs.rabbitmq.config;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.core.AmqpAdmin;
import org.springframework.amqp.rabbit.connection.CachingConnectionFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.boot.autoconfigure.amqp.RabbitProperties;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * TBS RabbitMQ配置类
 * <p>
 * 提供RabbitMQ相关组件的配置，包括连接工厂、RabbitTemplate、交换机、队列和绑定关系
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Slf4j
@Configuration
public class TbsRabbitMqConfig {

    @Resource
    private RabbitProperties rabbitProperties;

    /**
     * 创建RabbitMQ连接工厂
     * <p>
     * 作为Spring Boot自动配置的备选方案，当容器中不存在ConnectionFactory时生效
     * </p>
     *
     * @return ConnectionFactory实例
     */
    @Bean
    @ConditionalOnMissingBean(ConnectionFactory.class)
    public ConnectionFactory connectionFactory() {
        CachingConnectionFactory connectionFactory = new CachingConnectionFactory();

        if (rabbitProperties.getHost() != null) {
            connectionFactory.setHost(rabbitProperties.getHost());
        } else {
            connectionFactory.setHost("localhost");
        }

        connectionFactory.setPort(rabbitProperties.getPort());

        if (rabbitProperties.getUsername() != null) {
            connectionFactory.setUsername(rabbitProperties.getUsername());
        }

        if (rabbitProperties.getPassword() != null) {
            connectionFactory.setPassword(rabbitProperties.getPassword());
        }

        if (rabbitProperties.getVirtualHost() != null) {
            connectionFactory.setVirtualHost(rabbitProperties.getVirtualHost());
        } else {
            connectionFactory.setVirtualHost("/");
        }

        connectionFactory.setPublisherConfirmType(CachingConnectionFactory.ConfirmType.CORRELATED);
        connectionFactory.setCloseTimeout(10000);
        connectionFactory.setConnectionTimeout(10000);
        return connectionFactory;
    }

    /**
     * 创建RabbitTemplate用于发送消息
     *
     * @param connectionFactory 连接工厂
     * @return RabbitTemplate实例
     */
    @Bean
    @ConditionalOnMissingBean(RabbitTemplate.class)
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setConfirmCallback((correlationData, ack, cause) -> {
            if (!ack) {
                log.error("RabbitMQ消息发送失败: {}", cause);
            }
        });
        return template;
    }

    /**
     * 创建Rabbit管理器
     *
     * @param connectionFactory 连接工厂
     * @return AmqpAdmin实例
     */
    @Bean
    @ConditionalOnMissingBean(AmqpAdmin.class)
    public AmqpAdmin amqpAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

}
