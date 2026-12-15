package com.tbs.sql.routing.autoconfig;

import com.tbs.sql.autoconfig.SqlAutoConfiguration;
import com.tbs.sql.dialect.SqlDialectResolver;
import com.tbs.sql.dialect.SqlSourceDialectMapping;
import com.tbs.sql.properties.SqlProperty;
import com.tbs.sql.routing.config.RoutingProperties;
import com.tbs.sql.routing.datasource.RoutingDataSourceBeanPostProcessor;
import com.tbs.sql.routing.datasource.RoutingDataSourceRegistry;
import com.tbs.sql.routing.dialect.RoutingSqlSourceDialectMapping;
import com.tbs.sql.routing.i18n.SqlRoutingMessageSourceProvider;
import com.tbs.sql.routing.mapper.MapperRoutingBeanPostProcessor;
import com.tbs.sql.routing.registration.RoutingDataSourceRegistration;
import com.tbs.sql.routing.transaction.RoutingTransactionSourceGuard;
import com.tbs.sql.routing.validation.RoutingConfigurationValidator;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * 多数据源路由自动配置。
 *
 * <p>总开关 {@code tbs.sql.routing.enable=true} 时生效：不新增 DataSource BeanDefinition，
 * 通过后置处理器把 Boot 自动装配的默认数据源包装为延迟连接 + 路由数据源，再交由现有数据源装饰器包外层；
 * 副数据源通过配置或 {@link RoutingDataSourceRegistration} Bean 注册；Mapper 按实体元数据自动绑定路由上下文；
 * 启动期校验默认数据源包装与所有已注册源的方言映射可解析。主库 jkit 自动建表经同一装饰后路由数据源走默认主库，
 * 副库表结构由迁移脚本维护。</p>
 *
 * <p>排序在 {@link SqlAutoConfiguration} 之前，使路由方言映射在基座默认映射 Bean 的条件装配前注册；
 * 同时将路由方言映射标为 {@link Primary}，避免自动配置顺序差异导致映射注入被基座默认映射抢占。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see RoutingDataSourceRegistry
 * @see RoutingDataSourceBeanPostProcessor
 * @see MapperRoutingBeanPostProcessor
 */
@AutoConfiguration(before = SqlAutoConfiguration.class)
@ConditionalOnProperty(prefix = "tbs.sql.routing", name = "enable", havingValue = "true")
@EnableConfigurationProperties(RoutingProperties.class)
public class SqlRoutingAutoConfiguration {

    /**
     * 注册路由模块消息源。
     *
     * @return 消息源提供者
     */
    @Bean
    public SqlRoutingMessageSourceProvider sqlRoutingMessageSourceProvider() {
        return new SqlRoutingMessageSourceProvider();
    }

    /**
     * 注册事务数据源一致性保护。
     *
     * @return 事务数据源一致性保护
     */
    @Bean
    public RoutingTransactionSourceGuard routingTransactionSourceGuard() {
        return new RoutingTransactionSourceGuard();
    }

    /**
     * 注册默认数据源路由包装后置处理器。
     *
     * <p>以 static {@code @Bean} 注册，确保后置处理器早于任何单例实例化完成注册；
     * 其优先级高于数据源装饰后置处理器，最终包装链为 装饰器 → 延迟连接代理 → 路由数据源 → 原默认数据源。</p>
     *
     * @param registryProvider 路由数据源注册表提供者
     * @param guardProvider    事务数据源一致性保护提供者
     * @return 默认数据源路由包装后置处理器
     */
    @Bean
    static RoutingDataSourceBeanPostProcessor routingDataSourceBeanPostProcessor(
            ObjectProvider<RoutingDataSourceRegistry> registryProvider,
            ObjectProvider<RoutingTransactionSourceGuard> guardProvider) {
        return new RoutingDataSourceBeanPostProcessor(registryProvider, guardProvider);
    }

    /**
     * 注册 Mapper 路由上下文包装后置处理器。
     *
     * <p>以 static {@code @Bean} 注册，确保 Mapper Bean 初始化时能完成上下文包装。</p>
     *
     * @param guardProvider 事务数据源一致性保护提供者
     * @return Mapper 路由包装后置处理器
     */
    @Bean
    static MapperRoutingBeanPostProcessor mapperRoutingBeanPostProcessor(
            ObjectProvider<RoutingTransactionSourceGuard> guardProvider) {
        return new MapperRoutingBeanPostProcessor(guardProvider);
    }

    /**
     * 注册路由数据源注册表。
     *
     * @param properties    路由配置属性
     * @param registrations 副数据源注册描述 Bean 提供者
     * @return 路由数据源注册表
     */
    @Bean
    public RoutingDataSourceRegistry routingDataSourceRegistry(
            RoutingProperties properties, ObjectProvider<RoutingDataSourceRegistration> registrations) {
        return new RoutingDataSourceRegistry(properties, registrations.orderedStream().toList());
    }

    /**
     * 注册路由数据源方言映射，优先于基座属性默认映射生效。
     *
     * @param sqlProperty       SQL 模块配置属性
     * @param routingProperties 路由配置属性
     * @param registry          路由数据源注册表
     * @return 数据源与方言映射
     */
    @Bean
    @Primary
    public SqlSourceDialectMapping routingSqlSourceDialectMapping(
            SqlProperty sqlProperty, RoutingProperties routingProperties, RoutingDataSourceRegistry registry) {
        return new RoutingSqlSourceDialectMapping(sqlProperty, routingProperties, registry);
    }

    /**
     * 注册路由配置启动校验器。
     *
     * @param applicationContext Spring 上下文
     * @param registry           路由数据源注册表
     * @param dialectResolver    方言解析器
     * @return 路由配置启动校验器
     */
    @Bean
    public RoutingConfigurationValidator routingConfigurationValidator(
            ApplicationContext applicationContext, RoutingDataSourceRegistry registry,
            SqlDialectResolver dialectResolver) {
        return new RoutingConfigurationValidator(applicationContext, registry, dialectResolver);
    }
}
