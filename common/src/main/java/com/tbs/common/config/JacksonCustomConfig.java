package com.tbs.common.config;

import com.fasterxml.jackson.databind.module.SimpleModule;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.tbs.common.data.serializer.ToStringOrNumberDeserializer;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/**
 * Jackson 全局扩展配置
 * <p>
 * 通过 Jackson2ObjectMapperBuilder 注册模块，将 Long/long 序列化为字符串以避免前端精度丢失；
 * 反序列化兼容字符串与数字两种形式，且完全继承 spring.jackson.* 配置。
 * 本配置由 common 包统一提供，作用于所有复用统一 ObjectMapper 的场景。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
public class JacksonCustomConfig implements Jackson2ObjectMapperBuilderCustomizer {

    @Override
    public void customize(Jackson2ObjectMapperBuilder jacksonObjectMapperBuilder) {
        SimpleModule longToStringModule = new SimpleModule();
        /*
         * Long、基础 long 序列化输出字符串，解决雪花 ID 前端精度丢失；
         * 反序列化兼容字符串与数字两种形式。
         */
        longToStringModule.addSerializer(Long.class, ToStringSerializer.instance);
        longToStringModule.addSerializer(Long.TYPE, ToStringSerializer.instance);
        longToStringModule.addDeserializer(Long.class, new ToStringOrNumberDeserializer());
        longToStringModule.addDeserializer(Long.TYPE, new ToStringOrNumberDeserializer());
        jacksonObjectMapperBuilder.modulesToInstall(longToStringModule);
    }
}
