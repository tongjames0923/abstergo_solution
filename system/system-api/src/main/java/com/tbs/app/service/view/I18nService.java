package com.tbs.app.service.view;

import com.tbs.common.i18n.IMessageSource;
import com.tbs.shared.interfaces.service.IServiceTemplate;
import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;

/**
 * 国际化服务接口
 *
 * @author abstergo
 */
public interface I18nService extends IServiceTemplate<SystemI18nMessageEntity, Long>, IMessageSource {

    /**
     * 从数据库全量重载国际化消息内存快照。
     */
    void refreshCache();
}
