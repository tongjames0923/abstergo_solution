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
import org.jetbrains.annotations.Nullable;

import java.text.MessageFormat;
import java.util.*;

/**
 * 系统国际化消息服务
 * <p>
 * 读取 t_system_i18n_message 中的消息，按照 Spring MessageSource 语义完成 Locale 回退、 MessageFormat 参数格式化与默认文案兜底。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class I18nServiceImpl
    extends AbstractLogicDeleteFullFeatureServiceTemplate<SystemI18nMessageEntity, Long, SystemI18nMapper>
    implements I18nService, IStartup {

    @Resource
    private SystemI18nMapper systemI18nMapper;

    @Resource
    private I18nMessageCacheStore messageCacheStore;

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
     * 按 Locale 候选序列从 code 级缓存中查找有效消息
     *
     * @param code   消息编码
     * @param locale 请求 Locale
     * @return 消息模式，未命中返回 null
     */
    private String findMessage(String code, Locale locale) {
        Map<String, String> messages = messageCacheStore.loadByCode(code);
        for (String localeValue : localeCandidates(locale)) {
            String pattern = messages.get(localeValue);
            if (StrUtil.isNotEmpty(pattern)) {
                return pattern;
            }
        }
        return null;
    }

    /**
     * 构造 Locale 候选值，兼容 BCP47 与 Java Locale 两种存储格式
     *
     * @param locale 请求 Locale
     * @return Locale 候选值列表
     */
    private List<String> localeCandidates(Locale locale) {
        LinkedHashSet<String> candidates = new LinkedHashSet<>();
        addLocaleCandidates(candidates, locale);
        addLocaleCandidates(candidates, I18nContextHolder.getDefaultLocale());
        return new ArrayList<>(candidates);
    }

    /**
     * 将单个 Locale 展开为语言标签、完整 Locale 与语言码
     *
     * @param candidates Locale 候选集合
     * @param locale     待展开的 Locale
     */
    private void addLocaleCandidates(LinkedHashSet<String> candidates, Locale locale) {
        if (locale == null) {
            return;
        }
        candidates.add(locale.toLanguageTag());
        candidates.add(locale.toString());
        if (!locale.getLanguage().isEmpty()) {
            candidates.add(locale.getLanguage());
        }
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

        var existEntity = getMapper().query(EMPTY_ENTITY).where()
            .equal(SystemI18nMessageEntity::getMessageKey, entity.getMessageKey())
            .equal(SystemI18nMessageEntity::getMessageLocale, entity.getMessageLocale()).pour().fetchOne();
        AssertUtil.isTrue(existEntity != null).i18n("i18n.message.key.exists")
            .params(entity.getMessageKey(), entity.getMessageLocale()).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR)
            .throwIt();
        entity.setFlag(CommonFlagEnum.ACTIVE.getCode());
        getMapper().insert(entity);
        evictMessageCache(entity.getMessageKey());
        return entity;
    }

    @Override
    protected List<SystemI18nMessageEntity> updateBy(SystemI18nMessageEntity entity) {
        getMapper().updateByPrimaryKey(entity);
        evictMessageCache(entity.getMessageKey());
        return List.of(entity);
    }

    @Override
    protected SystemI18nMessageEntity compareAndUpdateValue(SystemI18nMessageEntity newOne,
        SystemI18nMessageEntity oldOne) {
        String previousKey = oldOne.getMessageKey();
        var existEntity = getMapper().query(EMPTY_ENTITY).where()
            .equal(SystemI18nMessageEntity::getMessageKey, newOne.getMessageKey())
            .equal(SystemI18nMessageEntity::getMessageLocale, newOne.getMessageLocale()).pour().fetchOne();
        AssertUtil.isTrue(existEntity != null).i18n("i18n.message.key.exists")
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

        evictMessageCache(previousKey);
        evictMessageCache(oldOne.getMessageKey());
        return oldOne;
    }

    /**
     * 逻辑删除后失效消息缓存
     *
     * @param id 消息ID
     * @return 已删除的消息实体
     */
    @Override
    protected SystemI18nMessageEntity handleDelete(SystemI18nMessageEntity id) {
        SystemI18nMessageEntity entity = super.handleDelete(id);
        if (entity != null) {
            evictMessageCache(entity.getMessageKey());
        }
        return entity;
    }

    @Override
    protected SystemI18nMapper getMapper() {
        return systemI18nMapper;
    }

    /**
     * 失效指定消息 code 的缓存
     *
     * @param code 消息编码
     */
    private void evictMessageCache(String code) {
        if (StrUtil.isNotEmpty(code)) {
            messageCacheStore.evictByCode(code);
        }
    }

    private static final SystemI18nMessageEntity EMPTY_ENTITY = new SystemI18nMessageEntity();

    @Override
    protected SystemI18nMessageEntity newEntity() {
        return EMPTY_ENTITY;
    }

    @Override
    public void startUp() throws RuntimeException {
        I18nUtil.setCustomMessageSource(this);
    }
}
