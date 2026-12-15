package com.tbs.sql.datasource.routing;

/**
 * 数据源路由解析 SPI：由数据源装饰层在每次获取连接前调用，决定本次连接使用的目标源。
 *
 * <p>本接口只提供路由能力点，路由策略（线程上下文、切面、多连接池管理等）由外部独立功能包实现并注册为
 * Bean 后自动接入；未注册实现时装饰层保持单数据源原有行为。</p>
 *
 * <h3>实现约定</h3>
 * <ul>
 *   <li>在 {@code getConnection} 同步路径上调用，实现必须轻量，禁止阻塞或发起数据库访问</li>
 *   <li>返回 {@code null}，或返回的 {@link DataSourceRoute#getDataSource()} 为 {@code null} 时，
 *       装饰层回退默认数据源；{@link DataSourceRoute#getDataSourceId()} 为空白时回退默认源标识</li>
 *   <li>不得返回装饰器自身，否则断言中断</li>
 *   <li>抛出异常将直接中断本次连接获取，不做吞并</li>
 * </ul>
 *
 * @author abstergo
 * @since 3.0.0
 * @see DataSourceRoute
 */
public interface IDataSourceRouteResolver {

    /**
     * 解析本次连接的目标源。
     *
     * <p>每个连接仅解析一次，连接生命周期内目标源固定；事务内切换路由不会改变已绑定连接的物理源。</p>
     *
     * @param defaultDataSourceId 默认数据源标识（被装饰 DataSource 的 Bean 名称）
     * @return 路由结果；返回 {@code null} 或目标数据源为 {@code null} 表示回退默认源
     */
    DataSourceRoute resolve(String defaultDataSourceId);
}
