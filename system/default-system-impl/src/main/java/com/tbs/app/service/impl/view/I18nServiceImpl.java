package com.tbs.app.service.impl.view;

import com.tbs.app.service.view.I18nService;
import com.tbs.async.delegate.AsyncDelegateInvoker;
import com.tbs.common.IStartup;
import com.tbs.common.delegate.IDelegateInvoker;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.i18n.I18nContextHolder;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.function.EnumUtil;
import com.tbs.shared.enums.CommonFlagEnum;
import com.tbs.shared.interfaces.service.AbstractLogicDeleteFullFeatureServiceTemplate;
import com.tbs.shared.mapper.SystemI18nMapper;
import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.text.MessageFormat;
import java.util.*;

/**
 * 系统国际化消息服务
 * <p>
 * 启动时把 t_system_i18n_message 全量加载为内存快照，读请求只走快照；通过本服务接口写入后事务提交即重载，
 * 另提供手动全量刷新入口。只回答请求 Locale 的精确命中，跨源回退由 {@link I18nUtil} 统一负责。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public class I18nServiceImpl
    extends AbstractLogicDeleteFullFeatureServiceTemplate<SystemI18nMessageEntity, Long, SystemI18nMapper>
    implements I18nService, IStartup {

    @Resource
    private SystemI18nMapper systemI18nMapper;

    /**
     * 消息内存快照：messageKey → (规范化 locale → 消息模式)，整体替换保证读取一致性
     */
    private volatile Map<String, Map<String, String>> messageCache = Map.of();

    @Override
    public String getMessage(String code) {
        return getMessage(code, null, code, I18nContextHolder.getLocale());
    }

    @Override
    public String getMessage(String code, @Nullable Object[] args) {
        return getMessage(code, args, code, I18nContextHolder.getLocale());
    }

    @Override
    public String getMessage(String code, @Nullable Object[] args, @Nullable String defaultMessage) {
        return getMessage(code, args, defaultMessage, I18nContextHolder.getLocale());
    }

    @Override
    public String getMessage(String code, @Nullable Object[] args, Locale locale) {
        return getMessage(code, args, code, locale);
    }

    @Override
    public String getMessage(String code, @Nullable Object[] args, @Nullable String defaultMessage, Locale locale) {
        String fallback = defaultMessage != null ? defaultMessage : code;
        if (StrUtil.isEmpty(code)) {
            return fallback;
        }
        String pattern = findMessage(code, locale);
        if (pattern == null) {
            return fallback;
        }
        return formatMessage(pattern, args, effectiveLocale(locale), fallback);
    }

    @Override
    public boolean hasMessage(String code) {
        return hasMessage(code, I18nContextHolder.getLocale());
    }

    @Override
    public boolean hasMessage(String code, Locale locale) {
        if (StrUtil.isEmpty(code)) {
            return false;
        }
        return findMessage(code, locale) != null;
    }

    /**
     * 按规范化后的 Locale 精确查找消息，不做默认语言兜底。
     *
     * @param code   消息编码
     * @param locale 请求 Locale
     * @return 消息模式，未命中返回 null
     */
    private String findMessage(String code, Locale locale) {
        String normalizedLocale = I18nUtil.normalizeLocale(locale);
        if (normalizedLocale == null) {
            return null;
        }
        Map<String, String> messages = messageCache.get(code);
        return messages == null ? null : messages.get(normalizedLocale);
    }

    public void refreshCache() {
        List<SystemI18nMessageEntity> entities = systemI18nMapper.query(new SystemI18nMessageEntity()).where()
            .equal(SystemI18nMessageEntity::getFlag, CommonFlagEnum.ACTIVE.getCode()).pour().fetch();
        Map<String, Map<String, String>> loaded = new HashMap<>();
        if (entities != null) {
            for (SystemI18nMessageEntity entity : entities) {
                String code = entity.getMessageKey();
                String locale = I18nUtil.normalizeLocale(entity.getMessageLocale());
                if (StrUtil.isEmpty(code) || locale == null || entity.getMessageValue() == null) {
                    continue;
                }
                loaded.computeIfAbsent(code, key -> new HashMap<>()).put(locale, entity.getMessageValue());
            }
        }
        Map<String, Map<String, String>> snapshot = new HashMap<>();
        loaded.forEach((code, messages) -> snapshot.put(code, Collections.unmodifiableMap(messages)));
        messageCache = Collections.unmodifiableMap(snapshot);
        log.info("国际化消息缓存已刷新，消息键数: {}", snapshot.size());
    }

    /**
     * 归一化请求 Locale
     *
     * @param locale 请求 Locale
     * @return 归一化后的 Locale
     */
    private Locale effectiveLocale(Locale locale) {
        return locale == null ? I18nContextHolder.getLocale() : locale;
    }

    /**
     * 使用 MessageFormat 按 Locale 格式化消息
     *
     * @param pattern  消息模式
     * @param args     参数
     * @param locale   Locale
     * @param fallback 格式化失败时的返回值
     * @return 格式化后的消息
     */
    private String formatMessage(String pattern, Object[] args, Locale locale, String fallback) {
        if (args == null || args.length == 0) {
            return pattern;
        }
        try {
            return new MessageFormat(pattern, locale).format(args);
        } catch (IllegalArgumentException e) {
            return fallback;
        }
    }

    @Override
    protected Integer getFlagDeleted() {
        return CommonFlagEnum.DELETED.getCode();
    }

    @Override
    protected Class<? extends IDelegateInvoker> pageVoBuildType() {
        return AsyncDelegateInvoker.class;
    }

    @Override
    protected SystemI18nMessageEntity insertNew(SystemI18nMessageEntity entity) {

        AssertUtil.isTrue(StrUtil.isEmpty(entity.getMessageKey()) ||
                StrUtil.isEmpty(entity.getMessageLocale()) ||
                StrUtil.isEmpty(entity.getMessageValue())).i18n("i18n.message.empty")
            .params(entity.getMessageKey(), entity.getMessageLocale()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .throwIt();

        String normalizedLocale = I18nUtil.normalizeLocale(entity.getMessageLocale());
        if (normalizedLocale != null) {
            entity.setMessageLocale(normalizedLocale);
        }
        var existEntity = getMapper().query(EMPTY_ENTITY).where()
            .equal(SystemI18nMessageEntity::getMessageKey, entity.getMessageKey())
            .equal(SystemI18nMessageEntity::getMessageLocale, entity.getMessageLocale()).pour().fetchOne();
        AssertUtil.isTrue(existEntity != null).i18n("i18n.message.key.exists")
            .params(entity.getMessageKey(), entity.getMessageLocale()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .throwIt();
        entity.setFlag(CommonFlagEnum.ACTIVE.getCode());
        getMapper().insert(entity);
        refreshCacheAfterCommit();
        return entity;
    }

    @Override
    protected List<SystemI18nMessageEntity> updateBy(SystemI18nMessageEntity entity) {
        getMapper().updateByPrimaryKey(entity);
        refreshCacheAfterCommit();
        return List.of(entity);
    }

    @Override
    protected SystemI18nMessageEntity compareAndUpdateValue(SystemI18nMessageEntity newOne,
        SystemI18nMessageEntity oldOne) {
        if (StrUtil.isNotEmpty(newOne.getMessageLocale())) {
            String normalizedLocale = I18nUtil.normalizeLocale(newOne.getMessageLocale());
            if (normalizedLocale != null) {
                newOne.setMessageLocale(normalizedLocale);
            }
        }
        var existEntity = getMapper().query(EMPTY_ENTITY).where()
            .equal(SystemI18nMessageEntity::getMessageKey, newOne.getMessageKey())
            .equal(SystemI18nMessageEntity::getMessageLocale, newOne.getMessageLocale()).pour().fetchOne();
        AssertUtil.isTrue(existEntity != null && !Objects.equals(existEntity.getId(), oldOne.getId()))
            .i18n("i18n.message.key.exists")
            .params(newOne.getMessageKey(), newOne.getMessageLocale()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .throwIt();

        if (StrUtil.isNotEmpty(newOne.getMessageValue())) {
            oldOne.setMessageValue(newOne.getMessageValue());
        }
        if (StrUtil.isNotEmpty(newOne.getMessageKey())) {
            oldOne.setMessageKey(newOne.getMessageKey());
        }
        if (StrUtil.isNotEmpty(newOne.getMessageLocale())) {
            oldOne.setMessageLocale(newOne.getMessageLocale());
        }

        if (newOne.getFlag() != null &&
            EnumUtil.isValidCode(CommonFlagEnum.class, newOne.getFlag()) &&
            !Objects.equals(newOne.getFlag(), oldOne.getFlag()) &&
            !Objects.equals(newOne.getFlag(), CommonFlagEnum.DELETED.getCode())) {
            oldOne.setFlag(newOne.getFlag());
        }
        return oldOne;
    }

    @Override
    protected SystemI18nMapper getMapper() {
        return systemI18nMapper;
    }

    /**
     * 写接口提交后全量重载内存快照，避免回滚后留下错误数据。
     */
    private void refreshCacheAfterCommit() {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            refreshCache();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                refreshCache();
            }
        });
    }

    private static final SystemI18nMessageEntity EMPTY_ENTITY = new SystemI18nMessageEntity();

    @Override
    protected SystemI18nMessageEntity newEntity() {
        return EMPTY_ENTITY;
    }

    @Override
    public void startUp() throws RuntimeException {
        I18nUtil.setCustomMessageSource(this);
        try {
            refreshCache();
        } catch (Exception e) {
            log.warn("国际化消息缓存预热失败", e);
        }
    }
}
