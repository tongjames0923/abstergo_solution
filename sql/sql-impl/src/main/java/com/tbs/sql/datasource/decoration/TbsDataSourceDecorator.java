package com.tbs.sql.datasource.decoration;

import com.tbs.sql.datasource.model.JdbcConnectionContext;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * DataSource 装饰器：基于 {@link DelegatingDataSource} 包装目标数据源，
 * 在 {@code getConnection} 系方法入口执行连接级拦截，并返回携带
 * 语句级拦截能力的手写 {@link Connection} 包装器。
 *
 * <p>元数据与委托方法由父类原样转发（{@code unwrap}、{@code getParentLogger} 等）；
 * 数据源标识优先取目标 Bean 名称。装饰为幂等包装，由
 * {@link DataSourceDecorationPostProcessor} 防御重复包装。</p>
 *
 * <h3>能力边界</h3>
 * <p>仅做拦截裁决，不改写 SQL、不获取参数值、不做多数据源路由。</p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TbsDataSourceDecorator extends DelegatingDataSource {

    /**
     * 拦截器链
     */
    private final InterceptorChain chain;

    /**
     * 数据源标识（目标 DataSource 的 Bean 名称）
     */
    private final String dataSourceId;

    /**
     * 构造数据源装饰器，按目标数据源自动解析数据源标识。
     *
     * @param target 被装饰的目标数据源
     * @param chain  拦截器链
     */
    public TbsDataSourceDecorator(DataSource target, InterceptorChain chain) {
        this(target, chain, resolveDataSourceId(target));
    }

    /**
     * 构造数据源装饰器。
     *
     * @param target       被装饰的目标数据源
     * @param chain        拦截器链
     * @param dataSourceId 数据源标识，透传给拦截上下文
     */
    public TbsDataSourceDecorator(DataSource target, InterceptorChain chain, String dataSourceId) {
        super(target);
        this.chain = chain;
        this.dataSourceId = dataSourceId;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return acquireConnection(null, () -> getTargetDataSource().getConnection());
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return acquireConnection(username, () -> getTargetDataSource().getConnection(username, password));
    }

    @Override
    public boolean equals(Object obj) {
        return getTargetDataSource().equals(obj);
    }

    @Override
    public int hashCode() {
        return getTargetDataSource().hashCode();
    }

    @Override
    public String toString() {
        return "TbsDataSourceDecorator[" + getTargetDataSource() + "]";
    }

    /**
     * 连接获取统一流程：准入裁决 → 取真实连接 → 包装代理。
     *
     * <p>若取真实连接阶段抛异常，连接不会创建、{@code close()} 也不会触发，
     * 此处主动归还准入阶段已占用的资源，避免许可泄漏。</p>
     *
     * @param userName   连接用户名，无参获取时为 null
     * @param connectionSupplier 真实取连接动作
     * @return 代理连接
     * @throws SQLException 取连接失败
     */
    private Connection acquireConnection(String userName, ConnectionSupplier connectionSupplier)
            throws SQLException {
        JdbcConnectionContext context = new JdbcConnectionContext(dataSourceId, userName,
                Thread.currentThread().getName(), System.currentTimeMillis());
        chain.checkConnection(context);
        Connection connection;
        try {
            connection = connectionSupplier.get();
        } catch (SQLException | RuntimeException e) {
            chain.releaseConnection(context);
            throw e;
        }
        return wrapConnection(connection, context);
    }

    /**
     * 解析数据源标识：优先取目标 Bean 名称，其次取目标类简名。
     *
     * @param dataSource 目标数据源
     * @return 数据源标识
     */
    private static String resolveDataSourceId(DataSource dataSource) {
        if (dataSource instanceof DataSourceDecorationPostProcessor.NamedDataSource named) {
            return named.getBeanName();
        }
        return dataSource.getClass().getSimpleName();
    }

    /**
     * 将真实连接包装为手写 Connection 装饰器。
     *
     * @param connection 真实连接
     * @param context    连接获取上下文，供 close() 时回调归还
     * @return 包装后的连接
     */
    private Connection wrapConnection(Connection connection, JdbcConnectionContext context) {
        return new TbsConnectionDecorator(connection, chain, dataSourceId, context);
    }

    /**
     * 真实取连接动作，允许抛出 {@link SQLException}。
     */
    @FunctionalInterface
    private interface ConnectionSupplier {
        Connection get() throws SQLException;
    }
}
