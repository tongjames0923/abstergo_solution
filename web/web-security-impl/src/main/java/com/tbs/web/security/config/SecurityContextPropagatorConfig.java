package com.tbs.web.security.config;

import com.tbs.common.context.ContextPropagator;
import com.tbs.web.security.propagator.SecurityContextPropagator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Spring Security 认证上下文传播器装配
 * <p>
 * 单独装配安全上下文传播器，供异步执行路径（托管线程池、Spring {@code @Async}、Spring MVC 异步）统一收集使用。
 * 独立于 {@code WebConfig} 装配，避免与 MVC 配置形成循环依赖。
 * </p>
 *
 * @author abstergo
 * @see ContextPropagator
 * @see SecurityContextPropagator
 */
@Configuration
public class SecurityContextPropagatorConfig {

    /**
     * 创建 Spring Security 认证上下文传播器
     *
     * @return 认证上下文传播器，传播安全上下文中的认证信息
     */
    @Bean
    ContextPropagator securityContextPropagator() {
        return new SecurityContextPropagator();
    }
}
