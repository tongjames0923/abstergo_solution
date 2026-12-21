package com.tbs.common.config;

import com.tbs.common.util.base.JsonUtils;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * ObjectMapper 统一配置
 * <p>
 * 复用 Spring Boot 自动配置的唯一 {@code jacksonObjectMapper}，仅通过 customizer 注入 common 兼容配置，
 * 不注册第二个 ObjectMapper Bean，也不启用 Jackson default typing（JSON 正文不携带类型信息）。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
public class JsonMapperConfig implements Jackson2ObjectMapperBuilderCustomizer {

    @Override
    public void customize(Jackson2ObjectMapperBuilder builder) {
        builder.postConfigurer(JsonUtils::configureMapper);
    }
}
