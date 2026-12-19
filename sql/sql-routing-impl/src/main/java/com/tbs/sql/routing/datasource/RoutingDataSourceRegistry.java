package com.tbs.sql.routing.datasource;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.sql.routing.config.RoutingHikariProperties;
import com.tbs.sql.routing.config.RoutingProperties;
import com.tbs.sql.routing.config.RoutingSourceProperties;
import com.tbs.sql.routing.registration.RoutingDataSourceRegistration;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.util.StringUtils;

import javax.sql.DataSource;
import java.util.*;
import java.util.function.Supplier;

/**
 * 路由数据源注册表：汇总配置与注册 Bean 声明的副数据源，创建并持有连接池，统一关闭。
 *
 * <p>副数据源池不作为 Spring DataSource Bean 注册，避免触发 Spring Boot 默认数据源自动配置退避。
 * 配置与注册 Bean 中出现重复标识、保留标识（{@code default}）或非法配置时启动期快速失败。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see RoutingDataSourceRegistration
 * @see RoutingSourceTarget
 */
public class RoutingDataSourceRegistry implements InitializingBean, DisposableBean {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(RoutingDataSourceRegistry.class);

    /**
     * 默认数据源保留标识
     */
    public static final String DEFAULT_SOURCE_ID = "default";

    /**
     * 路由配置属性
     */
    private final RoutingProperties properties;

    /**
     * 注册描述 Bean 集合
     */
    private final List<RoutingDataSourceRegistration> registrations;

    /**
     * 数据源标识到目标描述的映射
     */
    private final Map<String, RoutingSourceTarget> targetMap = new LinkedHashMap<>();

    /**
     * 数据源标识到配置方言名称的映射
     */
    private final Map<String, String> dialectMap = new LinkedHashMap<>();

    /**
     * 是否已初始化
     */
    private boolean initialized;

    /**
     * 构造路由数据源注册表。
     *
     * @param properties    路由配置属性，不能为 null
     * @param registrations 注册描述 Bean 集合，可为 null
     */
    public RoutingDataSourceRegistry(RoutingProperties properties,
                                     List<RoutingDataSourceRegistration> registrations) {
        AssertUtil.notNull(properties, "路由配置属性不能为空");
        this.properties = properties;
        this.registrations = registrations == null ? Collections.emptyList() : registrations;
    }

    /**
     * 初始化副数据源连接池。
     */
    @Override
    public void afterPropertiesSet() {
        if (initialized) {
            return;
        }
        try {
            Map<String, RoutingSourceProperties> sources = properties.getSources();
            if (sources != null) {
                for (Map.Entry<String, RoutingSourceProperties> entry : sources.entrySet()) {
                    registerConfiguredSource(entry.getKey(), entry.getValue());
                }
            }
            for (RoutingDataSourceRegistration registration : registrations) {
                registerBeanSource(registration);
            }
            initialized = true;
            log.debug("路由数据源注册表初始化完成：secondaryCount={}, sourceIds={}",
                targetMap.size(), targetMap.keySet());
        } catch (RuntimeException e) {
            destroy();
            throw e;
        }
    }

    /**
     * 关闭全部副数据源连接池。
     */
    @Override
    public void destroy() {
        for (RoutingSourceTarget target : targetMap.values()) {
            DataSource dataSource = target.getDataSource();
            if (dataSource instanceof AutoCloseable closeable) {
                try {
                    closeable.close();
                } catch (Exception e) {
                    log.warn("关闭路由数据源[{}]连接池失败", target.getSourceId(), e);
                }
            }
        }
        targetMap.clear();
        dialectMap.clear();
        initialized = false;
        log.debug("路由数据源注册表已关闭");
    }

    /**
     * 获取全部副数据源目标描述。
     *
     * @return 不可修改的目标描述列表，按注册顺序排列
     */
    public List<RoutingSourceTarget> targets() {
        return Collections.unmodifiableList(new ArrayList<>(targetMap.values()));
    }

    /**
     * 获取数据源标识到物理数据源的映射。
     *
     * @return 不可修改的映射
     */
    public Map<String, DataSource> secondaryDataSources() {
        Map<String, DataSource> result = new LinkedHashMap<>();
        for (Map.Entry<String, RoutingSourceTarget> entry : targetMap.entrySet()) {
            result.put(entry.getKey(), entry.getValue().getDataSource());
        }
        return Collections.unmodifiableMap(result);
    }

    /**
     * 获取全部副数据源标识。
     *
     * @return 不可修改的标识集合
     */
    public Set<String> sourceIds() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(targetMap.keySet()));
    }

    /**
     * 判断副数据源标识是否已注册。
     *
     * @param sourceId 数据源标识
     * @return true 表示已注册
     */
    public boolean contains(String sourceId) {
        return sourceId != null && targetMap.containsKey(sourceId.trim());
    }

    /**
     * 获取指定数据源配置的方言名称。
     *
     * @param sourceId 数据源标识
     * @return 方言名称，未配置时返回 null
     */
    public String configuredDialect(String sourceId) {
        if (sourceId == null) {
            return null;
        }
        return dialectMap.get(sourceId.trim());
    }

    /**
     * 注册配置驱动的副数据源。
     *
     * @param rawSourceId 配置键
     * @param source      副数据源配置
     */
    private void registerConfiguredSource(String rawSourceId, RoutingSourceProperties source) {
        String sourceId = validateSourceId(rawSourceId);
        ensureUniqueSourceId(sourceId);
        if (source == null) {
            fail("sql.routing.source.config-missing", sourceId);
        }
        String url = trimToNull(source.getUrl());
        if (url == null) {
            fail("sql.routing.source.url.empty", sourceId);
        }
        RoutingHikariProperties hikari = source.getHikari();
        DataSource dataSource = createHikariDataSource(sourceId, url, source.getUsername(), source.getPassword(),
            trimToNull(source.getDriverClassName()), hikari);
        String dialectName = trimToNull(source.getDialect());
        addTarget(new RoutingSourceTarget(sourceId, dataSource, dialectName));
        log.debug("注册配置路由数据源：sourceId={}, dialect={}", sourceId, dialectName);
    }

    /**
     * 注册 Bean 描述的副数据源。
     *
     * @param registration 注册描述 Bean
     */
    private void registerBeanSource(RoutingDataSourceRegistration registration) {
        if (registration == null) {
            fail("sql.routing.source.registration-null");
        }
        String sourceId = validateSourceId(registration.getSourceId());
        ensureUniqueSourceId(sourceId);
        Supplier<DataSource> supplier = registration.getDataSourceSupplier();
        if (supplier == null) {
            fail("sql.routing.source.supplier.empty", sourceId);
        }
        DataSource dataSource;
        try {
            dataSource = supplier.get();
        } catch (RuntimeException e) {
            AssertUtil.throwError(() -> new FormattedRuntimeException(e,
                I18nUtil.get("sql.routing.pool.create.failed", sourceId,
                    messageOf(e))));
            throw e;
        }
        if (dataSource == null) {
            fail("sql.routing.source.datasource.null", sourceId);
        }
        String dialectName = trimToNull(registration.getDialectName());
        addTarget(new RoutingSourceTarget(sourceId, dataSource, dialectName));
        log.debug("注册Bean路由数据源：sourceId={}, dialect={}, dataSourceClass={}",
            sourceId, dialectName, dataSource.getClass().getName());
    }

    /**
     * 创建 Hikari 连接池。
     *
     * @param sourceId        数据源标识
     * @param url             JDBC 地址
     * @param username        用户名
     * @param password        密码
     * @param driverClassName 驱动类名，可为 null
     * @param hikari          连接池参数
     * @return 连接池
     */
    private DataSource createHikariDataSource(String sourceId, String url, String username, String password,
                                             String driverClassName, RoutingHikariProperties hikari) {
        loadDriver(sourceId, driverClassName);
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        if (username != null) {
            config.setUsername(username);
        }
        if (password != null) {
            config.setPassword(password);
        }
        if (driverClassName != null) {
            config.setDriverClassName(driverClassName);
        }
        config.setPoolName("routing-" + sourceId);
        if (hikari != null) {
            if (StringUtils.hasText(hikari.getPoolName())) {
                config.setPoolName(hikari.getPoolName().trim());
            }
            if (hikari.getMinimumIdle() != null) {
                config.setMinimumIdle(hikari.getMinimumIdle());
            }
            if (hikari.getMaximumPoolSize() != null) {
                config.setMaximumPoolSize(hikari.getMaximumPoolSize());
            }
            if (hikari.getConnectionTimeout() != null) {
                config.setConnectionTimeout(hikari.getConnectionTimeout());
            }
            if (hikari.getIdleTimeout() != null) {
                config.setIdleTimeout(hikari.getIdleTimeout());
            }
            if (hikari.getMaxLifetime() != null) {
                config.setMaxLifetime(hikari.getMaxLifetime());
            }
            if (StringUtils.hasText(hikari.getConnectionTestQuery())) {
                config.setConnectionTestQuery(hikari.getConnectionTestQuery().trim());
            }
        }
        try {
            HikariDataSource dataSource = new HikariDataSource(config);
            log.debug("创建路由数据源连接池：sourceId={}, poolName={}, driverClassName={}",
                sourceId, config.getPoolName(), config.getDriverClassName());
            return dataSource;
        } catch (RuntimeException e) {
            AssertUtil.throwError(() -> new FormattedRuntimeException(e,
                I18nUtil.get("sql.routing.pool.create.failed", sourceId, messageOf(e))));
            throw e;
        }
    }

    /**
     * 预加载并校验 JDBC 驱动类。
     *
     * @param sourceId        数据源标识
     * @param driverClassName 驱动类名，可为 null
     */
    private void loadDriver(String sourceId, String driverClassName) {
        if (driverClassName == null) {
            return;
        }
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (classLoader == null) {
            classLoader = RoutingDataSourceRegistry.class.getClassLoader();
        }
        try {
            Class.forName(driverClassName, false, classLoader);
        } catch (ClassNotFoundException e) {
            AssertUtil.throwError(() -> new FormattedRuntimeException(e,
                I18nUtil.get("sql.routing.source.driver-not-found", sourceId, driverClassName)));
            throw new IllegalStateException(e);
        }
    }

    /**
     * 添加目标描述并记录方言。
     *
     * @param target 目标描述
     */
    private void addTarget(RoutingSourceTarget target) {
        targetMap.put(target.getSourceId(), target);
        if (target.getDialectName() != null) {
            dialectMap.put(target.getSourceId(), target.getDialectName());
        }
    }

    /**
     * 校验数据源标识合法性。
     *
     * @param rawSourceId 原始标识
     * @return 归一化后的标识
     */
    private String validateSourceId(String rawSourceId) {
        String sourceId = trimToNull(rawSourceId);
        if (sourceId == null) {
            fail("sql.routing.source.id.empty");
        }
        if (DEFAULT_SOURCE_ID.equalsIgnoreCase(sourceId)) {
            fail("sql.routing.source.id.reserved", sourceId);
        }
        return sourceId;
    }

    /**
     * 校验标识未重复注册。
     *
     * @param sourceId 数据源标识
     */
    private void ensureUniqueSourceId(String sourceId) {
        if (targetMap.containsKey(sourceId)) {
            fail("sql.routing.source.duplicate", sourceId);
        }
    }

    /**
     * 去首尾空白，空白返回 null。
     *
     * @param value 原始值
     * @return 归一化值或 null
     */
    private static String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 获取异常摘要文本。
     *
     * @param e 异常
     * @return 异常消息或类名
     */
    private static String messageOf(Throwable e) {
        String message = e.getMessage();
        return StringUtils.hasText(message) ? message : e.getClass().getName();
    }

    /**
     * 抛出国际化断言异常并返回 null 以便调用点终止。
     *
     * @param i18nKey 国际化资源键
     * @param params  资源参数
     * @param <T>     返回类型
     * @return 永不返回
     */
    private static <T> T fail(String i18nKey, Object... params) {
        AssertUtil.isTrue(true).i18n(i18nKey, params).throwIt();
        return null;
    }
}
