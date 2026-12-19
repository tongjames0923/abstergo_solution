package com.tbs.sql.routing.datasource;

import com.tbs.sql.datasource.decoration.TbsDataSourceDecorator;
import com.tbs.sql.routing.transaction.RoutingTransactionSourceGuard;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.core.Ordered;
import org.springframework.core.PriorityOrdered;
import org.springframework.jdbc.datasource.LazyConnectionDataSourceProxy;

import javax.sql.DataSource;

/**
 * 默认数据源路由包装后置处理器：将 Boot 自动装配的 {@code dataSource} 单例包装为
 * {@link LazyConnectionDataSourceProxy} + {@link RoutingDataSource}，不新增 DataSource BeanDefinition。
 *
 * <p>优先级最高，保证后续 {@code DataSourceDecorationPostProcessor} 把装饰器包在最外层。
 * 延迟连接代理使事务开启阶段不立即物化物理连接，从而允许首次 SQL 执行前由 Mapper 包装器确定路由标识；
 * 构造代理后显式调用 {@code setDefaultAutoCommit(true)} 固定前提，避免事务管理器在获取连接后调用
 * {@code getAutoCommit()} 时过早触发物理连接获取，不依赖 Spring 默认值或外部代理配置。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see RoutingDataSource
 */
public class RoutingDataSourceBeanPostProcessor implements BeanPostProcessor, PriorityOrdered {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(RoutingDataSourceBeanPostProcessor.class);

    /**
     * Spring Boot 默认数据源 Bean 名称
     */
    private static final String DEFAULT_DATA_SOURCE_BEAN_NAME = "dataSource";

    /**
     * 注册表提供者
     */
    private final ObjectProvider<RoutingDataSourceRegistry> registryProvider;

    /**
     * 事务一致性保护提供者
     */
    private final ObjectProvider<RoutingTransactionSourceGuard> guardProvider;

    /**
     * 构造包装后置处理器。
     *
     * @param registryProvider 注册表提供者
     * @param guardProvider    事务一致性保护提供者
     */
    public RoutingDataSourceBeanPostProcessor(ObjectProvider<RoutingDataSourceRegistry> registryProvider,
                                              ObjectProvider<RoutingTransactionSourceGuard> guardProvider) {
        this.registryProvider = registryProvider;
        this.guardProvider = guardProvider;
    }

    /**
     * 最高优先级，先于数据源装饰后置处理器执行。
     *
     * @return 顺序值
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    /**
     * 包装默认数据源 Bean。
     *
     * @param bean     Bean 实例
     * @param beanName Bean 名称
     * @return 包装后的数据源或原实例
     * @throws BeansException 包装异常
     */
    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (!(bean instanceof DataSource) || bean instanceof RoutingDataSource
            || bean instanceof LazyConnectionDataSourceProxy || bean instanceof TbsDataSourceDecorator) {
            return bean;
        }
        if (!DEFAULT_DATA_SOURCE_BEAN_NAME.equals(beanName)) {
            return bean;
        }
        RoutingDataSourceRegistry registry = registryProvider.getObject();
        RoutingTransactionSourceGuard guard = guardProvider.getObject();
        DataSource routing = new RoutingDataSource((DataSource) bean, registry, guard);
        LazyConnectionDataSourceProxy lazyProxy = new LazyConnectionDataSourceProxy();
        lazyProxy.setDefaultAutoCommit(true);
        lazyProxy.setTargetDataSource(routing);
        log.debug("默认数据源已包装为路由数据源：beanName={}, primaryClass={}, secondarySourceIds={}",
            beanName, bean.getClass().getName(), registry.sourceIds());
        return lazyProxy;
    }
}
