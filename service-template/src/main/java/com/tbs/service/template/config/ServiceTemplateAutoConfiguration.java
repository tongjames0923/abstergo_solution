package com.tbs.service.template.config;

import com.tbs.common.i18n.AbstractMessageSourceProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * 服务模板模块自动配置类。
 * <p>
 * 注册服务模板的 i18n 消息源提供者，使模块被单独依赖时通用 CRUD 文案仍可解析。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@AutoConfiguration
@ConditionalOnProperty(prefix = "tbs.service-template", name = "enable", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(ServiceTemplateProperty.class)
public class ServiceTemplateAutoConfiguration {

    /**
     * 注册服务模板消息源提供者
     *
     * @return 服务模板消息源提供者
     */
    @Bean
    public AbstractMessageSourceProvider serviceTemplateMessageSourceProvider() {
        return new ServiceTemplateMessageSourceProvider();
    }
}
