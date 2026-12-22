package com.tbs.app.config;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.databind.module.SimpleModule;
import com.tbs.app.service.user.model.ISystemUserDetails;
import com.tbs.app.service.user.model.impl.DefaultSystemUserDetails;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.springframework.security.core.GrantedAuthority;

import java.util.Collection;

/**
 * 系统用户详情 Jackson 特化兼容配置
 * <p>
 * userDetails 的具体模型由 system 提供，Web 只依赖 Spring Security 通用契约。
 * 本配置在 system 侧注册专用混进规则，序列化时排除密码与权限凭证字段，保留用户名、部门与权限编码等必要字段。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Configuration
public class SystemUserDetailsJacksonConfig implements Jackson2ObjectMapperBuilderCustomizer {

    @Override
    public void customize(Jackson2ObjectMapperBuilder builder) {
        SimpleModule module = new SimpleModule();
        module.setMixInAnnotation(ISystemUserDetails.class, SystemUserDetailsMixin.class);
        module.setMixInAnnotation(DefaultSystemUserDetails.class, SystemUserDetailsMixin.class);
        builder.modulesToInstall(module);
    }

    /**
     * 系统用户详情序列化混进规则
     */
    abstract static class SystemUserDetailsMixin {

        /**
         * 排除密码字段
         *
         * @return 密码
         */
        @JsonIgnore
        public abstract String getPassword();

        /**
         * 排除权限凭证字段
         *
         * @return 权限凭证集合
         */
        @JsonIgnore
        public abstract Collection<? extends GrantedAuthority> getAuthorities();
    }
}
