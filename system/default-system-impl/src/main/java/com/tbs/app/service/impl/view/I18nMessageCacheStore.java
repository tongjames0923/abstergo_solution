package com.tbs.app.service.impl.view;

import com.tbs.cache.expire.annotation.ExpireOn;
import com.tbs.shared.enums.CommonFlagEnum;
import com.tbs.shared.mapper.SystemI18nMapper;
import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;
import jakarta.annotation.Resource;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.tbs.app.service.impl.CacheNamesConstants.I18N_MESSAGE;

/**
 * 国际化消息缓存存取组件
 *
 * <p>
 * 以消息 code 作为缓存键，值为当前 code 下所有有效 locale 对应的消息模式。
 * 独立成组件可避免服务内部自调用导致 Spring Cache 代理失效。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Component
public class I18nMessageCacheStore {

    @Resource
    private SystemI18nMapper systemI18nMapper;

    /**
     * 按消息 code 加载全部有效 Locale 消息
     *
     * @param code 消息编码
     * @return locale 到消息模式的映射，未命中时返回空映射
     */
    @Cacheable(cacheNames = I18N_MESSAGE, key = "#code")
    @ExpireOn(cacheNames = I18N_MESSAGE, value = 10, timeUnit = TimeUnit.MINUTES)
    public Map<String, String> loadByCode(String code) {
        List<SystemI18nMessageEntity> entities = systemI18nMapper.query(new SystemI18nMessageEntity()).where()
            .equal(SystemI18nMessageEntity::getMessageKey, code)
            .equal(SystemI18nMessageEntity::getFlag, CommonFlagEnum.ACTIVE.getCode()).pour().fetch();
        if (entities == null || entities.isEmpty()) {
            return Map.of();
        }

        Map<String, String> messages = new LinkedHashMap<>();
        for (SystemI18nMessageEntity entity : entities) {
            if (entity.getMessageLocale() != null && entity.getMessageValue() != null) {
                messages.put(entity.getMessageLocale(), entity.getMessageValue());
            }
        }
        return Collections.unmodifiableMap(messages);
    }

    /**
     * 按消息 code 失效缓存
     *
     * @param code 消息编码
     */
    @CacheEvict(cacheNames = I18N_MESSAGE, key = "#code")
    public void evictByCode(String code) {
    }
}
