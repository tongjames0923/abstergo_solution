package com.tbs.common.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.tbs.common.util.base.JsonUtils;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

import java.util.List;

/**
 * 全局 ObjectMapper 统一装配
 * <p>
 * 由 common 提供唯一 ObjectMapper Bean，与 {@link JsonUtils} 的 fallback mapper 同源配置；
 * 各模块通过 Jackson2ObjectMapperBuilderCustomizer 扩展序列化规则，不再自行构建独立 mapper。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
public class JsonMapperConfig {

    /**
     * 构建全局统一的 ObjectMapper Bean
     *
     * @param customizers Spring 容器中的 Jackson 构建器定制器
     * @return 统一配置的 ObjectMapper 实例
     */
    @Bean
    @Primary
    public ObjectMapper tbsObjectMapper(List<Jackson2ObjectMapperBuilderCustomizer> customizers) {
        Jackson2ObjectMapperBuilder builder = Jackson2ObjectMapperBuilder.json();
        if (customizers != null) {
            customizers.forEach(customizer -> customizer.customize(builder));
        }
        ObjectMapper mapper = builder.build();
        JsonUtils.configureMapper(mapper);
        return mapper;
    }
}
