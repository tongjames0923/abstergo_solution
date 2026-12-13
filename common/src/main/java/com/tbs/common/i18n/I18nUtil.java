package com.tbs.common.i18n;

import com.tbs.common.util.framework.SpringUtil;
import lombok.extern.slf4j.Slf4j;
import org.jetbrains.annotations.Nullable;
import org.springframework.context.MessageSource;

import java.util.Locale;
import java.util.MissingResourceException;
import java.util.Objects;
import java.util.Optional;

/**
 * 国际化工具类
 * <p>
 * 提供静态方法获取国际化消息，自动集成Spring MessageSource（如果可用）
 * <p>
 * 使用方式：
 * <pre>
 * // 简单消息
 * String msg = I18nUtil.get("user.not.found");
 *
 * // 带参数的消息
 * String msg = I18nUtil.get("validation.min.length", new Object[]{8});
 *
 * // 指定语言
 * String msg = I18nUtil.get("user.not.found", Locale.ENGLISH);
 * </pre>
 *
 * @author abstergo
 */
@Slf4j
public final class I18nUtil {

    private static final String DEFAULT_MESSAGE_SOURCE_BEAN_NAME = "messageSource";

    /**
     * 消息未命中的哨兵值，用于区分“确实没有文案”和“文案内容恰好等于 code”
     */
    private static final String MISSING = "\u0000TBS_I18N_MISSING\u0000";

    /**
     * Spring MessageSource实例（延迟加载）
     */
    private static volatile MessageSource springMessageSource;

    /**
     * 自定义消息源实例（可通过setCustomMessageSource设置）
     */
    private static volatile IMessageSource customMessageSource;

    private I18nUtil() {
        // 工具类，禁止实例化
    }

    /**
     * 获取国际化消息
     *
     * @param code 消息代码
     * @return 消息内容
     */

    public static String get(String code) {
        return get(code, (Object[])null);
    }

    /**
     * 获取国际化消息（带参数）
     *
     * @param code 消息代码
     * @param args 消息参数
     * @return 消息内容
     */

    public static String get(String code, @Nullable Object... args) {
        return get(code, args, I18nContextHolder.getLocale());
    }

    /**
     * 获取国际化消息（指定语言）
     *
     * @param code   消息代码
     * @param locale 语言区域
     * @return 消息内容
     */

    public static String get(String code, Locale locale) {
        return get(code, null, locale);
    }

    /**
     * 获取国际化消息（带参数，指定语言）
     *
     * @param code   消息代码
     * @param args   消息参数
     * @param locale 语言区域
     * @return 消息内容
     */

    public static String get(String code, @Nullable Object[] args, Locale locale) {
        return resolve(code, args, locale, null);
    }

    /**
     * 获取国际化消息（带默认消息）
     *
     * @param code           消息代码
     * @param args           消息参数
     * @param defaultMessage 默认消息
     * @return 消息内容
     */

    public static String get(String code, @Nullable Object[] args, @Nullable String defaultMessage) {
        return resolve(code, args, I18nContextHolder.getLocale(), defaultMessage);
    }

    /**
     * 按 (key, locale) 粒度跨消息源协商，顺序为：自定义源精确语言、Spring 源精确语言、
     * Spring 源默认语言、调用方默认值。数据库消息不参与默认语言兜底，避免目标语言未启用时串到中文。
     *
     * @param code           消息代码
     * @param args           消息参数
     * @param locale         请求语言
     * @param defaultMessage 全部未命中时的返回值，为 null 时返回代码本身
     * @return 消息内容
     */
    private static String resolve(String code, @Nullable Object[] args, Locale locale,
        @Nullable String defaultMessage) {
        Locale target = locale == null ? I18nContextHolder.getLocale() : locale;
        Locale defaultLocale = I18nContextHolder.getDefaultLocale();

        String value = lookupCustom(code, args, target);
        if (value != null) {
            return value;
        }
        value = lookupSpring(code, args, target);
        if (value != null) {
            return value;
        }
        if (!Objects.equals(normalizeLocale(target), normalizeLocale(defaultLocale))) {
            value = lookupSpring(code, args, defaultLocale);
            if (value != null) {
                return value;
            }
        }
        return defaultMessage != null ? defaultMessage : code;
    }

    /**
     * 仅查询自定义消息源的精确语言命中，未命中返回 null。
     *
     * @param code   消息代码
     * @param args   消息参数
     * @param locale 语言区域
     * @return 命中的消息，未命中返回 null
     */
    private static String lookupCustom(String code, @Nullable Object[] args, Locale locale) {
        IMessageSource custom = customMessageSource;
        if (custom == null) {
            return null;
        }
        String value = custom.getMessage(code, args, MISSING, locale);
        if (MISSING.equals(value)) {
            log.debug("国际化消息 DB 源未命中: key={}, locale={}", code, locale);
            return null;
        }
        log.debug("国际化消息 DB 源命中: key={}, locale={}, value={}", code, locale, value);
        return value;
    }

    /**
     * 仅查询 Spring 消息源的精确语言命中，未命中返回 null。
     *
     * @param code   消息代码
     * @param args   消息参数
     * @param locale 语言区域
     * @return 命中的消息，未命中返回 null
     */
    private static String lookupSpring(String code, @Nullable Object[] args, Locale locale) {
        MessageSource spring = getSpringMessageSource();
        if (spring == null) {
            return null;
        }
        String value;
        try {
            value = spring.getMessage(code, args, MISSING, locale);
        } catch (MissingResourceException ex) {
            /*
             * Spring 在 cacheSeconds >= 0 时不吞掉缺失 basename 的 MissingResourceException，
             * 单个模块的资源包缺失会冒泡中断整条 i18n 查找链（如登录校验）。此处降级为未命中，
             * 交由 resolve 继续按默认语言 → defaultMessage → code 回退，避免拖垮业务。
             */
            log.warn("国际化消息 properties 源资源包缺失，已降级为未命中: key={}, locale={}, 原因={}", code, locale, ex.getMessage());
            return null;
        }
        if (MISSING.equals(value)) {
            log.debug("国际化消息 properties 源未命中: key={}, locale={}", code, locale);
            return null;
        }
        log.debug("国际化消息 properties 源命中: key={}, locale={}, value={}", code, locale, value);
        return value;
    }

    /**
     * 判断是否存在指定代码的消息
     *
     * @param code 消息代码
     * @return 是否存在
     */
    public static boolean has(String code) {
        if (code == null || code.isEmpty()) {
            return false;
        }
        return !MISSING.equals(resolve(code, null, I18nContextHolder.getLocale(), MISSING));
    }

    /**
     * 获取Spring MessageSource实例（延迟加载）
     *
     * @return MessageSource实例，如果不存在返回null
     */
    @Nullable
    private static MessageSource getSpringMessageSource() {
        if (springMessageSource == null) {
            synchronized (I18nUtil.class) {
                if (springMessageSource == null) {
                    try {
                        springMessageSource = SpringUtil.getBean(MessageSource.class);
                    } catch (Exception e) {
                        log.debug("Spring MessageSource不可用", e);
                    }
                }
            }
        }
        return springMessageSource;
    }

    /**
     * 设置自定义消息源
     * <p>
     * 如果不使用Spring，可以通过此方法设置自定义的IMessageSource实现
     *
     * @param messageSource 自定义消息源
     */
    public static void setCustomMessageSource(IMessageSource messageSource) {
        customMessageSource = messageSource;
        log.info("设置自定义MessageSource: {}", messageSource.getClass().getName());
    }

    /**
     * 获取当前使用的自定义消息源
     *
     * @return 自定义消息源，如果未设置返回Optional.empty()
     */

    public static Optional<IMessageSource> getCustomMessageSource() {
        return Optional.ofNullable(customMessageSource);
    }

    /**
     * 清除Spring MessageSource缓存
     * <p>
     * 用于测试或重新初始化场景
     */
    public static void clearSpringMessageSourceCache() {
        springMessageSource = null;
    }

    /**
     * 将 Locale 字符串解析为规范 Locale：语言小写、地区大写。
     *
     * @param localeStr 形如 zh_CN、en-us、ja 的语言字符串
     * @return 规范 Locale，无法解析时返回 null
     */
    @Nullable
    public static Locale parseLocale(String localeStr) {
        if (localeStr == null || localeStr.isBlank()) {
            return null;
        }
        String[] parts = localeStr.trim().replace('-', '_').split("_");
        String language = parts[0].toLowerCase(Locale.ROOT);
        if (language.isEmpty()) {
            return null;
        }
        if (parts.length >= 2 && !parts[1].isEmpty()) {
            return new Locale(language, parts[1].toUpperCase(Locale.ROOT));
        }
        return new Locale(language);
    }

    /**
     * 将 Locale 规范化为唯一存储形式：语言小写、地区大写，形如 zh_CN。
     *
     * @param locale 语言区域
     * @return 规范化字符串，无法规范化时返回 null
     */
    @Nullable
    public static String normalizeLocale(Locale locale) {
        if (locale == null) {
            return null;
        }
        String language = locale.getLanguage().toLowerCase(Locale.ROOT);
        if (language.isEmpty()) {
            return null;
        }
        String country = locale.getCountry().toUpperCase(Locale.ROOT);
        return country.isEmpty() ? language : language + "_" + country;
    }

    /**
     * 将 Locale 字符串规范化为唯一存储形式。
     *
     * @param localeStr 语言字符串
     * @return 规范化字符串，无法规范化时返回 null
     */
    @Nullable
    public static String normalizeLocale(String localeStr) {
        return normalizeLocale(parseLocale(localeStr));
    }

    /**
     * 解析 Accept-Language 头，按 q 权重从高到低取第一个可接受的 Locale，q=0 会被跳过。
     *
     * @param header Accept-Language 请求头
     * @return 语言区域，无法解析时返回 null
     */
    @Nullable
    public static Locale parseAcceptLanguage(String header) {
        if (header == null || header.isBlank()) {
            return null;
        }
        try {
            return Locale.LanguageRange.parse(header).stream()
                .filter(range -> range.getWeight() > 0)
                .findFirst()
                .map(range -> Locale.forLanguageTag(range.getRange()))
                .orElse(null);
        } catch (IllegalArgumentException e) {
            log.debug("解析Accept-Language失败，回退到首段: {}", header, e);
            return parseLocale(header.split(",")[0].trim().split(";")[0].trim());
        }
    }

    /**
     * 获取当前Locale
     *
     * @return 当前Locale
     */

    public static Locale getCurrentLocale() {
        return I18nContextHolder.getLocale();
    }

    /**
     * 设置当前Locale
     *
     * @param locale 语言区域
     */
    public static void setCurrentLocale(Locale locale) {
        I18nContextHolder.setLocale(locale);
    }
}
