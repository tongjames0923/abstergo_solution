package com.tbs.sql.datasource.routing;

import javax.sql.DataSource;

/**
 * 一次连接获取的路由结果：指定本次连接应使用的物理数据源及其源标识。
 *
 * <p>由 {@link IDataSourceRouteResolver} 返回给数据源装饰层，不承担 SQL 方言选择职责。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
public final class DataSourceRoute {

    /**
     * 目标数据源标识，写入连接上下文与执行上下文，供拦截、限流与 SQL 观测按源区分
     */
    private final String dataSourceId;

    /**
     * 目标物理数据源
     */
    private final DataSource dataSource;

    /**
     * 构造路由结果。
     *
     * @param dataSourceId 目标数据源标识，可为空白，由装饰层回退默认源标识
     * @param dataSource   目标物理数据源，为 null 时由装饰层回退默认数据源
     */
    public DataSourceRoute(String dataSourceId, DataSource dataSource) {
        this.dataSourceId = dataSourceId;
        this.dataSource = dataSource;
    }

    /**
     * 获取目标数据源标识。
     *
     * @return 目标数据源标识
     */
    public String getDataSourceId() {
        return dataSourceId;
    }

    /**
     * 获取目标物理数据源。
     *
     * @return 目标物理数据源
     */
    public DataSource getDataSource() {
        return dataSource;
    }
}
