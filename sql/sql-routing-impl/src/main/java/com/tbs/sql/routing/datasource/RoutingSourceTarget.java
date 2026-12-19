package com.tbs.sql.routing.datasource;

import javax.sql.DataSource;

/**
 * 已注册路由数据源的目标描述，供连接路由、方言映射与启动校验共用。
 *
 * @author abstergo
 * @since 3.0.0
 */
public final class RoutingSourceTarget {

    /**
     * 数据源标识
     */
    private final String sourceId;

    /**
     * 目标物理数据源
     */
    private final DataSource dataSource;

    /**
     * 配置的方言名称，可为 null
     */
    private final String dialectName;

    /**
     * 构造路由源目标描述。
     *
     * @param sourceId    数据源标识
     * @param dataSource  目标物理数据源
     * @param dialectName 方言名称，可为 null
     */
    public RoutingSourceTarget(String sourceId, DataSource dataSource, String dialectName) {
        this.sourceId = sourceId;
        this.dataSource = dataSource;
        this.dialectName = dialectName;
    }

    /**
     * 获取数据源标识。
     *
     * @return 数据源标识
     */
    public String getSourceId() {
        return sourceId;
    }

    /**
     * 获取目标物理数据源。
     *
     * @return 目标物理数据源
     */
    public DataSource getDataSource() {
        return dataSource;
    }

    /**
     * 获取方言名称。
     *
     * @return 方言名称，可为 null
     */
    public String getDialectName() {
        return dialectName;
    }
}
