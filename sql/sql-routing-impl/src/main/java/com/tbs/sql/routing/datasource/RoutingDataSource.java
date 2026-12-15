package com.tbs.sql.routing.datasource;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.datasource.context.SqlSourceContext;
import com.tbs.sql.routing.transaction.RoutingTransactionSourceGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.datasource.lookup.AbstractRoutingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 路由数据源：按当前线程 {@link SqlSourceContext} 选择默认主库或已注册副库连接池。
 *
 * <p>默认标识（{@code default}）映射 Boot 自动装配的主数据源；其它标识映射注册表管理的副库池。
 * 未绑定的未知标识通过断言快速失败，避免静默回退到主库导致数据写错库。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see RoutingDataSourceRegistry
 * @see SqlSourceContext
 */
public class RoutingDataSource extends AbstractRoutingDataSource {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(RoutingDataSource.class);

    /**
     * 默认数据源标识
     */
    public static final String DEFAULT_SOURCE_KEY = RoutingDataSourceRegistry.DEFAULT_SOURCE_ID;

    /**
     * 默认主数据源
     */
    private final DataSource primaryDataSource;

    /**
     * 数据源标识到物理数据源的映射
     */
    private final Map<String, DataSource> targets;

    /**
     * 事务数据源一致性保护
     */
    private final RoutingTransactionSourceGuard transactionGuard;

    /**
     * 构造路由数据源。
     *
     * @param primaryDataSource 默认主数据源
     * @param registry          副数据源注册表
     * @param transactionGuard  事务数据源一致性保护
     */
    public RoutingDataSource(DataSource primaryDataSource, RoutingDataSourceRegistry registry,
                             RoutingTransactionSourceGuard transactionGuard) {
        AssertUtil.notNull(primaryDataSource, "默认主数据源不能为空");
        AssertUtil.notNull(registry, "路由数据源注册表不能为空");
        AssertUtil.notNull(transactionGuard, "事务数据源一致性保护不能为空");
        this.primaryDataSource = primaryDataSource;
        this.transactionGuard = transactionGuard;
        Map<String, DataSource> targetMap = new LinkedHashMap<>();
        targetMap.put(DEFAULT_SOURCE_KEY, primaryDataSource);
        targetMap.putAll(registry.secondaryDataSources());
        this.targets = targetMap;
        setTargetDataSources(new LinkedHashMap<>(targetMap));
        setDefaultTargetDataSource(primaryDataSource);
        afterPropertiesSet();
        log.debug("路由数据源初始化完成：primary={}, sourceIds={}",
            primaryDataSource.getClass().getName(), targetMap.keySet());
    }

    /**
     * 获取当前路由选择键。
     *
     * @return 当前数据源标识，未绑定上下文时为默认标识
     */
    @Override
    protected Object determineCurrentLookupKey() {
        String sourceId = SqlSourceContext.current();
        return sourceId == null ? DEFAULT_SOURCE_KEY : sourceId;
    }

    /**
     * 解析当前查找键对应的目标数据源。
     *
     * @return 目标数据源
     */
    @Override
    protected DataSource determineTargetDataSource() {
        Object lookupKey = determineCurrentLookupKey();
        String sourceId = lookupKey == null ? DEFAULT_SOURCE_KEY : lookupKey.toString();
        return resolveTarget(sourceId);
    }

    /**
     * 从路由数据源获取连接，并记录事务内源标识。
     *
     * @return 物理连接
     * @throws SQLException 获取连接失败
     */
    @Override
    public Connection getConnection() throws SQLException {
        String sourceId = currentSourceKey();
        DataSource target = resolveTarget(sourceId);
        log.debug("路由数据源获取连接：sourceId={}, target={}", sourceId, target.getClass().getName());
        Connection connection = target.getConnection();
        transactionGuard.recordConnectionSource(sourceId);
        return connection;
    }

    /**
     * 使用指定用户名密码从路由数据源获取连接，并记录事务内源标识。
     *
     * @param username 用户名
     * @param password 密码
     * @return 物理连接
     * @throws SQLException 获取连接失败
     */
    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        String sourceId = currentSourceKey();
        DataSource target = resolveTarget(sourceId);
        log.debug("路由数据源获取指定账号连接：sourceId={}, target={}, username={}",
            sourceId, target.getClass().getName(), username);
        Connection connection = target.getConnection(username, password);
        transactionGuard.recordConnectionSource(sourceId);
        return connection;
    }

    /**
     * 获取当前数据源标识，未绑定上下文时为默认标识。
     *
     * @return 数据源标识
     */
    private String currentSourceKey() {
        String sourceId = SqlSourceContext.current();
        return sourceId == null ? DEFAULT_SOURCE_KEY : sourceId;
    }

    /**
     * 按数据源标识查找目标数据源，未知标识快速失败。
     *
     * @param sourceId 数据源标识
     * @return 目标数据源
     */
    private DataSource resolveTarget(String sourceId) {
        DataSource target = targets.get(sourceId);
        if (target == null) {
            log.debug("路由数据源未找到目标池：sourceId={}, registered={}", sourceId, targets.keySet());
            AssertUtil.isTrue(true).i18n("sql.routing.source.not-registered", sourceId,
                targets.keySet().toString()).throwIt();
            return primaryDataSource;
        }
        return target;
    }
}
