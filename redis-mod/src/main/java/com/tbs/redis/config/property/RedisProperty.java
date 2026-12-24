package com.tbs.redis.config.property;

import lombok.Data;
import org.redisson.client.codec.Codec;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Redis配置属性类
 * <p>
 * 通过@ConfigurationProperties注解绑定tbs.redis前缀的配置属性
 * 用于配置Redis相关功能的开关和序列化器。
 * 不再使用@Component注册，改由Redis配置类显式声明Bean，避免重复导入时重复注册
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@ConfigurationProperties("tbs.redis")
public class RedisProperty {

    /**
     * 是否启用Redis功能
     * <p>
     * 控制是否加载和初始化Redis相关组件
     * </p>
     */
    private boolean enable = false;

    /**
     * Redis值的编解码器类
     * <p>
     * 指定用于Redis值编解码的Redisson Codec实现类
     * 默认使用内部类型化序列化 profile 的 TypedPayloadRedisSerializer（非 final 对象自动套类型化信封）
     * </p>
     */
    private Class<? extends Codec> valueSerializer = null;

}
