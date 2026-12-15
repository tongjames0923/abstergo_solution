package com.tbs.sql.dialect;

import com.tbs.sql.properties.SqlProperty;

import java.util.Map;

/**
 * 基于配置属性的数据源与方言映射实现。
 *
 * <p>从 {@link SqlProperty#getDatasourceDialects()} 读取数据源标识到方言名称的映射，
 * 从 {@link SqlProperty#getDefaultDialect()} 读取默认方言名称。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlSourceDialectMapping
 */
public class PropertySqlSourceDialectMapping implements SqlSourceDialectMapping {

    /**
     * SQL 模块配置属性
     */
    private final SqlProperty sqlProperty;

    /**
     * 构造配置驱动的映射。
     *
     * @param sqlProperty SQL 模块配置属性，不能为 null
     */
    public PropertySqlSourceDialectMapping(SqlProperty sqlProperty) {
        this.sqlProperty = sqlProperty;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String dialectName(String dataSourceId) {
        if (sqlProperty == null || dataSourceId == null) {
            return null;
        }
        Map<String, String> mappings = sqlProperty.getDatasourceDialects();
        return mappings == null ? null : mappings.get(dataSourceId);
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String defaultDialectName() {
        return sqlProperty == null ? null : sqlProperty.getDefaultDialect();
    }
}
