package com.tbs.sql.datasource.decoration;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.datasource.model.JdbcConnectionContext;
import com.tbs.sql.datasource.routing.DataSourceRoute;
import com.tbs.sql.datasource.routing.IDataSourceRouteResolver;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.util.logging.Logger;

/**
 * DataSource 装饰器：对容器内的目标数据源做透明包装，
 * 在 {@code getConnection} 系方法入口执行连接级拦截，并返回携带
 * 语句级拦截能力的 {@link Connection} 动态代理。
 *
 * <h3>兼容性红线</h3>
 * <ul>
 *   <li>{@code unwrap} / {@code isWrapperFor} / {@code getParentLogger} 等元数据方法严格透传，
 *       保证 Hikari 连接池健康检查与 Spring 事务同步器行为不被破坏</li>
 *   <li>{@code equals} / {@code hashCode} 委托目标对象，避免池化连接的身份判定异常</li>
 *   <li>装饰为幂等包装：重复包装由 {@link DataSourceDecorationPostProcessor} 防御</li>
 * </ul>
 *
 * <h3>能力边界</h3>
 * <p>仅做拦截裁决，不改写 SQL、不获取参数值；提供数据源路由能力点：若注册了
 * {@link IDataSourceRouteResolver}，在每次 {@code getConnection} 前解析目标数据源与源标识，
 * 路由策略与多源管理由外部功能包实现，本类不感知。</p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class TbsDataSourceDecorator implements DataSource {

    /**
     * 被装饰的目标数据源
     */
    private final DataSource target;

    /**
     * 拦截器链
     */
    private final InterceptorChain chain;

    /**
     * 数据源标识（目标 DataSource 的 Bean 名称）
     */
    private final String dataSourceId;

    /**
     * 可选路由解析器，为 null 时保持单数据源行为
     */
    private final IDataSourceRouteResolver routeResolver;

    /**
     * 构造数据源装饰器（不启用路由解析）。
     *
     * @param target       被装饰的目标数据源
     * @param chain        拦截器链
     * @param dataSourceId 数据源标识，透传给拦截上下文
     */
    public TbsDataSourceDecorator(DataSource target, InterceptorChain chain, String dataSourceId) {
        this(target, chain, dataSourceId, null);
    }

    /**
     * 构造数据源装饰器。
     *
     * @param target        被装饰的默认数据源
     * @param chain         拦截器链
     * @param dataSourceId  默认数据源标识，透传给拦截上下文
     * @param routeResolver 可选路由解析器，为 null 时不解析路由、直接使用默认数据源
     */
    public TbsDataSourceDecorator(DataSource target, InterceptorChain chain, String dataSourceId,
                                  IDataSourceRouteResolver routeResolver) {
        this.target = target;
        this.chain = chain;
        this.dataSourceId = dataSourceId;
        this.routeResolver = routeResolver;
    }

    @Override
    public Connection getConnection() throws SQLException {
        return acquireConnection(null, DataSource::getConnection);
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        return acquireConnection(username, target -> target.getConnection(username, password));
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return target.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        target.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        target.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return target.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return target.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        return target.unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return target.isWrapperFor(iface);
    }

    @Override
    public boolean equals(Object obj) {
        return target.equals(obj);
    }

    @Override
    public int hashCode() {
        return target.hashCode();
    }

    @Override
    public String toString() {
        return "TbsDataSourceDecorator[" + target + "]";
    }

    /**
     * 连接获取统一流程：路由解析 → 准入裁决 → 取真实连接 → 包装代理。
     *
     * <p>若配置了路由解析器，先解析本次连接的目标源与源标识；未命中或目标源为空时回退默认数据源与默认标识。
     * 解析后的源标识写入连接上下文并透传至语句执行上下文。若取真实连接阶段抛异常，连接不会创建、
     * {@code close()} 也不会触发，此处主动归还准入阶段已占用的资源，避免许可泄漏。</p>
     *
     * @param userName           连接用户名，无参获取时为 null
     * @param connectionSupplier 基于已解析目标数据源的真实取连接动作
     * @return 代理连接
     * @throws SQLException 取连接失败
     */
    private Connection acquireConnection(String userName, ConnectionSupplier connectionSupplier)
            throws SQLException {
        DataSource resolvedTarget = this.target;
        String resolvedId = this.dataSourceId;
        if (routeResolver != null) {
            DataSourceRoute route = routeResolver.resolve(this.dataSourceId);
            if (route != null && route.getDataSource() != null) {
                AssertUtil.isTrue(route.getDataSource() == this)
                        .i18n("sql.datasource.route.self.reference").throwIt();
                resolvedTarget = route.getDataSource();
                if (route.getDataSourceId() != null && !route.getDataSourceId().isBlank()) {
                    resolvedId = route.getDataSourceId();
                }
            }
        }
        JdbcConnectionContext context = new JdbcConnectionContext(resolvedId, userName,
                Thread.currentThread().getName(), System.currentTimeMillis());
        chain.checkConnection(context);
        Connection connection;
        try {
            connection = connectionSupplier.get(resolvedTarget);
        } catch (SQLException | RuntimeException e) {
            chain.releaseConnection(context);
            throw e;
        }
        return wrapConnection(connection, context, resolvedId);
    }

    /**
     * 将真实连接包装为携带语句级拦截的动态代理。
     *
     * @param connection 真实连接
     * @param context    连接获取上下文，供 close() 时回调归还
     * @param resolvedId 解析后的目标源标识
     * @return 代理连接
     */
    private Connection wrapConnection(Connection connection, JdbcConnectionContext context, String resolvedId) {
        Class<?>[] interfaces = connection.getClass().getInterfaces();
        if (interfaces.length == 0) {
            interfaces = new Class<?>[]{Connection.class};
        }
        return (Connection) Proxy.newProxyInstance(connection.getClass().getClassLoader(),
                interfaces, new ConnectionInvocationHandler(connection, chain, resolvedId, context));
    }

    /**
     * 真实取连接动作，允许抛出 {@link SQLException}。
     */
    @FunctionalInterface
    private interface ConnectionSupplier {
        Connection get(DataSource target) throws SQLException;
    }
}
