package com.tbs.sql.datasource.context;

import javax.sql.DataSource;

/**
 * 数据源代理装饰器
 */
public interface IDatasourceProxyDecorator {
    /**
     * 装饰数据源
     *
     * @param dataSource 数据源
     * @return 装饰后的数据源
     */
    DataSource decorate(DataSource dataSource);
}
