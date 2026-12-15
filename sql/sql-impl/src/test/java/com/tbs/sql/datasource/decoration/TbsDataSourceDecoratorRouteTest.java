package com.tbs.sql.datasource.decoration;

import com.tbs.sql.datasource.interceptor.JdbcExecutionInterceptor;
import com.tbs.sql.datasource.model.InterceptVerdict;
import com.tbs.sql.datasource.model.JdbcConnectionContext;
import com.tbs.sql.datasource.model.JdbcExecuteContext;
import com.tbs.sql.datasource.routing.DataSourceRoute;
import com.tbs.sql.datasource.routing.IDataSourceRouteResolver;
import org.junit.jupiter.api.Test;

import javax.sql.DataSource;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@link TbsDataSourceDecorator} 路由能力点单测：不依赖 Spring 容器与真实数据库。
 *
 * <p>覆盖默认回退、路由切换、源标识透传与自引用防御。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
class TbsDataSourceDecoratorRouteTest {

    @Test
    void noResolverUsesDefaultTargetAndId() throws SQLException {
        RecordingInterceptor recorder = new RecordingInterceptor();
        AtomicInteger defaultCalls = new AtomicInteger();
        TbsDataSourceDecorator decorator = new TbsDataSourceDecorator(
                fakeDataSource("default", defaultCalls), chain(recorder), "default");
        executeSql(decorator);
        assertEquals(1, defaultCalls.get());
        assertEquals(List.of("default"), recorder.connectionIds);
        assertEquals(List.of("default"), recorder.releaseIds);
        assertEquals(List.of("default"), recorder.executionIds);
    }

    @Test
    void resolverRoutesToTargetSource() throws SQLException {
        RecordingInterceptor recorder = new RecordingInterceptor();
        AtomicInteger defaultCalls = new AtomicInteger();
        AtomicInteger routedCalls = new AtomicInteger();
        DataSource routed = fakeDataSource("secondary", routedCalls);
        IDataSourceRouteResolver resolver = defaultId -> new DataSourceRoute("secondary", routed);
        TbsDataSourceDecorator decorator = new TbsDataSourceDecorator(
                fakeDataSource("default", defaultCalls), chain(recorder), "default", resolver);
        executeSql(decorator);
        assertEquals(0, defaultCalls.get());
        assertEquals(1, routedCalls.get());
        assertEquals(List.of("secondary"), recorder.connectionIds);
        assertEquals(List.of("secondary"), recorder.releaseIds);
        assertEquals(List.of("secondary"), recorder.executionIds);
    }

    @Test
    void nullRouteFallsBackToDefault() throws SQLException {
        RecordingInterceptor recorder = new RecordingInterceptor();
        AtomicInteger defaultCalls = new AtomicInteger();
        TbsDataSourceDecorator decorator = new TbsDataSourceDecorator(
                fakeDataSource("default", defaultCalls), chain(recorder), "default", defaultId -> null);
        executeSql(decorator);
        assertEquals(1, defaultCalls.get());
        assertEquals(List.of("default"), recorder.connectionIds);
    }

    @Test
    void routeWithNullDataSourceFallsBackToDefault() throws SQLException {
        RecordingInterceptor recorder = new RecordingInterceptor();
        AtomicInteger defaultCalls = new AtomicInteger();
        IDataSourceRouteResolver resolver = defaultId -> new DataSourceRoute("secondary", null);
        TbsDataSourceDecorator decorator = new TbsDataSourceDecorator(
                fakeDataSource("default", defaultCalls), chain(recorder), "default", resolver);
        executeSql(decorator);
        assertEquals(1, defaultCalls.get());
        assertEquals(List.of("default"), recorder.connectionIds);
    }

    @Test
    void blankRouteIdFallsBackToDefaultId() throws SQLException {
        RecordingInterceptor recorder = new RecordingInterceptor();
        AtomicInteger routedCalls = new AtomicInteger();
        DataSource routed = fakeDataSource("secondary", routedCalls);
        IDataSourceRouteResolver resolver = defaultId -> new DataSourceRoute("  ", routed);
        TbsDataSourceDecorator decorator = new TbsDataSourceDecorator(
                fakeDataSource("default", new AtomicInteger()), chain(recorder), "default", resolver);
        executeSql(decorator);
        assertEquals(1, routedCalls.get());
        assertEquals(List.of("default"), recorder.connectionIds);
        assertEquals(List.of("default"), recorder.executionIds);
    }

    @Test
    void resolverReturningDecoratorItselfFailsFast() {
        RecordingInterceptor recorder = new RecordingInterceptor();
        TbsDataSourceDecorator[] holder = new TbsDataSourceDecorator[1];
        IDataSourceRouteResolver resolver = defaultId -> new DataSourceRoute("loop", holder[0]);
        holder[0] = new TbsDataSourceDecorator(
                fakeDataSource("default", new AtomicInteger()), chain(recorder), "default", resolver);
        assertThrows(RuntimeException.class, holder[0]::getConnection);
        assertTrue(recorder.connectionIds.isEmpty());
    }

    private static InterceptorChain chain(RecordingInterceptor recorder) {
        return new InterceptorChain(() -> List.of(recorder), new SqlExcludeRule(List.of()));
    }

    private static void executeSql(DataSource dataSource) throws SQLException {
        try (Connection connection = dataSource.getConnection();
             PreparedStatement statement = connection.prepareStatement("select 1")) {
            statement.execute();
        }
    }

    private static DataSource fakeDataSource(String tag, AtomicInteger connectionCalls) {
        return (DataSource) Proxy.newProxyInstance(DataSource.class.getClassLoader(),
                new Class<?>[]{DataSource.class}, (proxy, method, args) -> {
                    if ("getConnection".equals(method.getName())) {
                        connectionCalls.incrementAndGet();
                        return fakeConnection(tag);
                    }
                    if ("toString".equals(method.getName())) {
                        return "DataSource[" + tag + "]";
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private static Connection fakeConnection(String tag) {
        return (Connection) Proxy.newProxyInstance(Connection.class.getClassLoader(),
                new Class<?>[]{Connection.class}, (proxy, method, args) -> {
                    if ("prepareStatement".equals(method.getName())) {
                        return fakeStatement(tag);
                    }
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    if ("toString".equals(method.getName())) {
                        return "Connection[" + tag + "]";
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private static PreparedStatement fakeStatement(String tag) {
        return (PreparedStatement) Proxy.newProxyInstance(PreparedStatement.class.getClassLoader(),
                new Class<?>[]{PreparedStatement.class}, (proxy, method, args) -> {
                    if ("execute".equals(method.getName())) {
                        return true;
                    }
                    if ("close".equals(method.getName())) {
                        return null;
                    }
                    if ("toString".equals(method.getName())) {
                        return "Statement[" + tag + "]";
                    }
                    if ("hashCode".equals(method.getName())) {
                        return System.identityHashCode(proxy);
                    }
                    if ("equals".equals(method.getName())) {
                        return proxy == args[0];
                    }
                    return defaultValue(method.getReturnType());
                });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == double.class) {
            return 0d;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        return '\0';
    }

    /**
     * 记录连接/执行上下文源标识的测试拦截器。
     */
    private static final class RecordingInterceptor implements JdbcExecutionInterceptor {

        private final List<String> connectionIds = new ArrayList<>();
        private final List<String> releaseIds = new ArrayList<>();
        private final List<String> executionIds = new ArrayList<>();

        @Override
        public InterceptVerdict interceptConnection(JdbcConnectionContext context) {
            connectionIds.add(context.getDataSourceId());
            return InterceptVerdict.allow();
        }

        @Override
        public void onConnectionRelease(JdbcConnectionContext context) {
            releaseIds.add(context.getDataSourceId());
        }

        @Override
        public InterceptVerdict interceptExecution(JdbcExecuteContext context) {
            executionIds.add(context.getDataSourceId());
            return InterceptVerdict.allow();
        }
    }
}
