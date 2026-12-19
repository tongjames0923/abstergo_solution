package com.tbs.sql.dialect;

/**
 * 数据源标识与方言名称的映射契约。
 *
 * <p>默认实现从 {@code tbs.sql.default-dialect} 与 {@code tbs.sql.datasource-dialects}
 * 读取配置；后续独立路由包可注册自定义实现，将数据源注册信息转换为方言名称。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see PropertySqlSourceDialectMapping
 */
public interface SqlSourceDialectMapping {

    /**
     * 获取指定数据源标识对应的方言名称。
     *
     * @param dataSourceId 数据源标识，不能为空
     * @return 方言名称；未配置时返回 null
     */
    String dialectName(String dataSourceId);

    /**
     * 获取默认方言名称。
     *
     * @return 默认方言名称；未配置时返回 null
     */
    String defaultDialectName();
}
