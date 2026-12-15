package com.tbs.sql.routing.dialect;

import com.tbs.sql.dialect.SqlSourceDialectMapping;
import com.tbs.sql.properties.SqlProperty;
import com.tbs.sql.routing.config.RoutingProperties;
import com.tbs.sql.routing.datasource.RoutingDataSourceRegistry;

import java.util.Map;

/**
 * 路由数据源与方言名称映射：融合路由源配置方言与基座属性映射。
 *
 * <p>数据源标识映射优先取路由源配置的 {@code dialect}，缺省回退
 * {@code tbs.sql.datasource-dialects}；默认方言优先取 {@code tbs.sql.routing.default-dialect}，
 * 缺省回退 {@code tbs.sql.default-dialect}。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlSourceDialectMapping
 */
public class RoutingSqlSourceDialectMapping implements SqlSourceDialectMapping {

    /**
     * SQL 模块配置属性
     */
    private final SqlProperty sqlProperty;

    /**
     * 路由配置属性
     */
    private final RoutingProperties routingProperties;

    /**
     * 路由数据源注册表
     */
    private final RoutingDataSourceRegistry registry;

    /**
     * 构造路由方言映射。
     *
     * @param sqlProperty       SQL 模块配置属性
     * @param routingProperties 路由配置属性
     * @param registry          路由数据源注册表
     */
    public RoutingSqlSourceDialectMapping(SqlProperty sqlProperty, RoutingProperties routingProperties,
                                          RoutingDataSourceRegistry registry) {
        this.sqlProperty = sqlProperty;
        this.routingProperties = routingProperties;
        this.registry = registry;
    }

    /**
     * 获取数据源标识对应的方言名称。
     *
     * @param dataSourceId 数据源标识
     * @return 方言名称，未配置时返回 null
     */
    @Override
    public String dialectName(String dataSourceId) {
        String sourceId = trimToNull(dataSourceId);
        if (sourceId == null) {
            return null;
        }
        String routedDialect = registry == null ? null : registry.configuredDialect(sourceId);
        if (routedDialect != null) {
            return routedDialect;
        }
        if (sqlProperty == null) {
            return null;
        }
        Map<String, String> mappings = sqlProperty.getDatasourceDialects();
        return mappings == null ? null : trimToNull(mappings.get(sourceId));
    }

    /**
     * 获取默认方言名称。
     *
     * @return 默认方言名称，未配置时返回 null
     */
    @Override
    public String defaultDialectName() {
        String routedDefault = routingProperties == null ? null : trimToNull(routingProperties.getDefaultDialect());
        if (routedDefault != null) {
            return routedDefault;
        }
        return sqlProperty == null ? null : trimToNull(sqlProperty.getDefaultDialect());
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
}
