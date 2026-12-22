package com.tbs.common.config;

import com.tbs.common.config.property.TypedPayloadProperty;
import com.tbs.common.data.envelope.ITypedPayloadPolicy;
import com.tbs.common.data.envelope.SimpleTypedPayloadPolicy;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 类型化载荷信封策略装配
 * <p>
 * 按 {@link TypedPayloadProperty} 的排除清单装配默认策略 Bean；业务可提供自定义
 * {@link ITypedPayloadPolicy} Bean 覆盖。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
@EnableConfigurationProperties(TypedPayloadProperty.class)
public class TypedPayloadConfig {

    /**
     * 默认类型化载荷信封策略
     *
     * @param property 排除配置属性
     * @return 信封策略
     */
    @Bean
    @ConditionalOnMissingBean(ITypedPayloadPolicy.class)
    public ITypedPayloadPolicy typedPayloadPolicy(TypedPayloadProperty property) {
        return new SimpleTypedPayloadPolicy(property.getExcludedTypes(), property.getExcludedPackages(),
            property.getForcedTypes());
    }
}
