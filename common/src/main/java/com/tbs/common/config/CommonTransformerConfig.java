package com.tbs.common.config;

import com.tbs.common.data.ITransformer;
import com.tbs.common.data.envelope.TypedPayloadTransformer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 通用序列化默认装配
 * <p>
 * 注册基于 {@link TypedPayloadTransformer} 的默认 bytes 序列化 Bean（内部序列化 profile，自动处理非 final 多态载荷并兼容旧数据），
 * 各模块通过适配层复用该能力。业务可按 Bean 名称 {@code jsonTransformer} 提供自定义实现覆盖默认 Bean。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
public class CommonTransformerConfig {

    /**
     * 默认 JSON 序列化转换器
     *
     * @return 基于类型化载荷协议的对象字节转换器
     */
    @Bean
    @ConditionalOnMissingBean(name = "jsonTransformer")
    public ITransformer<Object> jsonTransformer() {
        return new TypedPayloadTransformer();
    }
}
