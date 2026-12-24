package com.tbs.redis.config;

import com.tbs.common.util.base.BeanUtil;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.redis.codec.TypedPayloadRedisSerializer;
import com.tbs.redis.config.property.RedisProperty;
import com.tbs.redis.constants.RedisBeanNameConstants;
import jakarta.annotation.Resource;
import org.redisson.client.codec.Codec;
import org.redisson.config.Config;
import org.redisson.spring.starter.RedissonAutoConfigurationCustomizer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Redis基础配置类
 * <p>
 * 提供Redis相关基础组件的配置，包括Redisson客户端和Redis编解码器
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(RedisProperty.class)
public class BasicRedisConfig {

    @Value("${spring.data.redis.host:localhost}")
    private String host;
    @Value("${spring.data.redis.port:6379}")
    private Integer port;
    @Value("${spring.data.redis.timeout:30000}")
    private long timeout;
    @Value("${spring.data.redis.password:123456}")
    private String password;

    @Resource
    RedisProperty property;

    @Bean
    RedissonAutoConfigurationCustomizer redissonAutoConfigurationCustomizer() {
        return new RedissonAutoConfigurationCustomizer() {
            @Override
            public void customize(Config configuration) {
                var codec = SpringUtil.getBeanOptional(Codec.class)
                    .orElseGet(() -> SpringUtil.getBean(RedisBeanNameConstants.REDIS_VALUE_SERIALIZER, Codec.class));
                configuration.setCodec(codec);
                configuration.setThreads(8);
                configuration.setNettyThreads(8);
            }
        };
    }

    /**
     * 创建Redis值编解码器
     * <p>
     * 默认使用类型化载荷信封编解码器（内部序列化 profile，自动处理非 final 多态对象并兼容旧普通 JSON 数据）；
     * 可通过 tbs.redis.value-serializer 指定自定义 Redisson Codec 实现，仅当不存在 REDIS_VALUE_SERIALIZER 实例时创建。
     * </p>
     *
     * @return Redis值编解码器
     * @throws Throwable 构建过程中可能出现的异常
     */
    @Bean(RedisBeanNameConstants.REDIS_VALUE_SERIALIZER)
    @ConditionalOnMissingBean(name = RedisBeanNameConstants.REDIS_VALUE_SERIALIZER)
    @ConditionalOnProperty(prefix = "tbs.redis", value = "enable", havingValue = "true", matchIfMissing = true)
    Codec valueSerializer() throws Throwable {
        return BeanUtil.buildBeanFromProperties(() -> new TypedPayloadRedisSerializer(),
            property.getValueSerializer(),
            BeanUtil::buildByEmptyArgs);
    }

}
