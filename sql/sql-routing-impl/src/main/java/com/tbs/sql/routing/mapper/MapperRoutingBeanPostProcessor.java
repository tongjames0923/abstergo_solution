package com.tbs.sql.routing.mapper;

import com.tbs.sql.datasource.context.SqlSourceContext;
import com.tbs.sql.mapper.MapperEntityTypeResolver;
import com.tbs.sql.metadata.EntityMetadataExtractor;
import com.tbs.sql.routing.transaction.RoutingTransactionSourceGuard;
import org.apache.ibatis.binding.MapperProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;

import java.lang.reflect.*;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mapper 路由上下文包装后置处理器：为 MyBatis Mapper 代理按实体元数据自动绑定数据源标识。
 *
 * <p>识别 MyBatis {@link MapperProxy} 产品 Bean，按 Mapper 接口泛型实体读取
 * {@code @Table.catalog} / {@code @SelectSQL.dataSourceId} 得到数据源标识，
 * 在每次 Mapper 方法调用期间通过 {@link SqlSourceContext} 显式绑定并在结束后恢复；
 * 默认数据源 Mapper 会显式清空上下文，避免嵌套调用时串用外层其它数据源。</p>
 *
 * <p>无泛型实体的内部 Mapper（如原始 SQL 执行 Mapper）不包装，沿用外层业务 Mapper 已绑定的上下文。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlSourceContext
 */
public class MapperRoutingBeanPostProcessor implements BeanPostProcessor {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(MapperRoutingBeanPostProcessor.class);

    /**
     * Mapper 接口到路由信息的缓存
     */
    private static final Map<Class<?>, MapperRoute> ROUTE_CACHE = new ConcurrentHashMap<>();

    /**
     * MapperProxy.mapperInterface 反射字段缓存
     */
    private static volatile Field mapperInterfaceField;

    /**
     * 事务数据源一致性保护提供者
     */
    private final ObjectProvider<RoutingTransactionSourceGuard> guardProvider;

    /**
     * 构造 Mapper 路由后置处理器。
     *
     * @param guardProvider 事务数据源一致性保护提供者
     */
    public MapperRoutingBeanPostProcessor(ObjectProvider<RoutingTransactionSourceGuard> guardProvider) {
        this.guardProvider = guardProvider;
    }

    /**
     * 包装 MyBatis Mapper 代理 Bean。
     *
     * @param bean     Bean 实例
     * @param beanName Bean 名称
     * @return 包装后的 Mapper 代理或原实例
     * @throws BeansException 包装异常
     */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (!Proxy.isProxyClass(bean.getClass())) {
            return bean;
        }
        InvocationHandler handler = Proxy.getInvocationHandler(bean);
        if (!(handler instanceof MapperProxy<?>)) {
            return bean;
        }
        Class<?> mapperInterface = resolveMapperInterface(handler);
        if (mapperInterface == null) {
            return bean;
        }
        MapperRoute route = ROUTE_CACHE.computeIfAbsent(mapperInterface, MapperRoute::resolve);
        if (!route.routable) {
            log.debug("Mapper无实体泛型，跳过路由包装：mapperInterface={}, beanName={}",
                mapperInterface.getName(), beanName);
            return bean;
        }
        Class<?>[] interfaces = bean.getClass().getInterfaces();
        if (interfaces.length == 0) {
            interfaces = new Class<?>[]{mapperInterface};
        }
        RoutingTransactionSourceGuard guard = guardProvider.getObject();
        log.debug("包装Mapper路由上下文：mapperInterface={}, sourceId={}, beanName={}",
            mapperInterface.getName(), route.sourceId == null ? "default" : route.sourceId, beanName);
        return Proxy.newProxyInstance(bean.getClass().getClassLoader(), interfaces,
            new MapperRoutingInvocationHandler(bean, mapperInterface, route.sourceId, guard));
    }

    /**
     * 从 MapperProxy 反射读取 Mapper 接口类型。
     *
     * @param handler MapperProxy 调用处理器
     * @return Mapper 接口类型，解析失败返回 null
     */
    private static Class<?> resolveMapperInterface(InvocationHandler handler) {
        try {
            Field field = mapperInterfaceField;
            if (field == null) {
                field = MapperProxy.class.getDeclaredField("mapperInterface");
                field.setAccessible(true);
                mapperInterfaceField = field;
            }
            Object value = field.get(handler);
            return value instanceof Class<?> mapperInterface ? mapperInterface : null;
        } catch (ReflectiveOperationException e) {
            log.warn("读取 MyBatis MapperProxy.mapperInterface 字段失败，跳过路由包装", e);
            return null;
        }
    }

    /**
     * Mapper 路由信息：是否可路由以及解析出的数据源标识。
     */
    private static final class MapperRoute {

        /**
         * 不可路由占位（无实体泛型）
         */
        private static final MapperRoute NOT_ROUTABLE = new MapperRoute(false, null);

        /**
         * 是否可路由
         */
        private final boolean routable;

        /**
         * 数据源标识，null 表示默认数据源
         */
        private final String sourceId;

        /**
         * 构造路由信息。
         *
         * @param routable 是否可路由
         * @param sourceId 数据源标识，可为 null
         */
        private MapperRoute(boolean routable, String sourceId) {
            this.routable = routable;
            this.sourceId = sourceId;
        }

        /**
         * 解析 Mapper 接口对应的路由信息。
         *
         * @param mapperInterface Mapper 接口类型
         * @return 路由信息
         */
        private static MapperRoute resolve(Class<?> mapperInterface) {
            Class<?> entityClass = MapperEntityTypeResolver.resolveEntityClass(mapperInterface);
            if (entityClass == null) {
                return NOT_ROUTABLE;
            }
            return new MapperRoute(true, EntityMetadataExtractor.resolveDataSourceId(entityClass));
        }
    }

    /**
     * Mapper 路由调用处理器：调用前绑定显式数据源上下文，调用后恢复。
     */
    private static final class MapperRoutingInvocationHandler implements InvocationHandler {

        /**
         * 原始 Mapper 代理
         */
        private final Object target;

        /**
         * Mapper 接口类型
         */
        private final Class<?> mapperInterface;

        /**
         * 数据源标识，null 表示默认数据源
         */
        private final String sourceId;

        /**
         * 事务数据源一致性保护
         */
        private final RoutingTransactionSourceGuard guard;

        /**
         * 构造调用处理器。
         *
         * @param target         原始 Mapper 代理
         * @param mapperInterface Mapper 接口类型
         * @param sourceId       数据源标识，可为 null
         * @param guard          事务数据源一致性保护
         */
        private MapperRoutingInvocationHandler(Object target, Class<?> mapperInterface, String sourceId,
                                               RoutingTransactionSourceGuard guard) {
            this.target = target;
            this.mapperInterface = mapperInterface;
            this.sourceId = sourceId;
            this.guard = guard;
        }

        /**
         * 处理 Mapper 方法调用。
         *
         * @param proxy  外部代理
         * @param method 被调用方法
         * @param args   方法参数
         * @return 调用结果
         * @throws Throwable 业务异常或反射异常
         */
        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            if (method.getDeclaringClass() == Object.class) {
                return invokeTarget(method, args);
            }
            guard.checkMapperSource(sourceId);
            log.debug("Mapper路由上下文绑定：mapperInterface={}, sourceId={}, method={}",
                mapperInterface.getName(), sourceId == null ? "default" : sourceId, method.getName());
            try {
                return SqlSourceContext.callWithExplicit(sourceId, () -> {
                    try {
                        return invokeTarget(method, args);
                    } catch (Throwable t) {
                        throw new MapperInvocationFailure(t);
                    }
                });
            } catch (MapperInvocationFailure failure) {
                Throwable cause = failure.getCause();
                if (cause instanceof RuntimeException runtimeException) {
                    throw runtimeException;
                }
                if (cause instanceof Error error) {
                    throw error;
                }
                throw cause;
            }
        }

        /**
         * 反射调用原始 Mapper 代理方法并解包目标异常。
         *
         * @param method 方法
         * @param args   参数
         * @return 调用结果
         * @throws Throwable 目标异常或反射异常
         */
        private Object invokeTarget(Method method, Object[] args) throws Throwable {
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw e.getTargetException();
            } catch (IllegalAccessException e) {
                throw new MapperInvocationFailure(e);
            }
        }
    }

    /**
     * 携带受检异常的内部包装，用于穿过 Supplier 接口并最终原样抛出。
     */
    private static final class MapperInvocationFailure extends RuntimeException {

        /**
         * 构造异常包装。
         *
         * @param cause 原始异常
         */
        private MapperInvocationFailure(Throwable cause) {
            super(cause);
        }
    }
}
