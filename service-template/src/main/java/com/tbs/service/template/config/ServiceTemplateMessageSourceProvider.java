package com.tbs.service.template.config;

import com.tbs.common.i18n.AbstractMessageSourceProvider;

/**
 * 服务模板模块消息源提供者。
 * <p>
 * 注册 messages-service-template basename，使通用 CRUD 校验文案在独立依赖本模块时仍可被解析。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class ServiceTemplateMessageSourceProvider extends AbstractMessageSourceProvider {

    @Override
    public String getBasename() {
        return "messages-service-template";
    }

    @Override
    public int getOrder() {
        return -550;
    }
}
