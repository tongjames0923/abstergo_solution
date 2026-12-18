package com.tbs.service.template.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 服务模板模块配置属性类
 *
 * @author abstergo
 * @since 1.0.0
 */
@ConfigurationProperties("tbs.service-template")
public class ServiceTemplateProperty {

    /**
     * 模块总开关，默认开启以保持既有模板能力可用
     */
    private boolean enable = true;

    /**
     * 获取模块总开关
     *
     * @return 开启返回 true
     */
    public boolean isEnable() {
        return enable;
    }

    /**
     * 设置模块总开关
     *
     * @param enable 是否开启
     */
    public void setEnable(boolean enable) {
        this.enable = enable;
    }
}
