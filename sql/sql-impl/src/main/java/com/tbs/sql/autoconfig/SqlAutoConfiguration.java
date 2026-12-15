package com.tbs.sql.autoconfig;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.constants.OrderConstants;
import com.tbs.sql.datasource.interceptor.JdbcExecutionInterceptor;
import com.tbs.sql.datasource.interceptor.impl.FullTableUpdateBlockInterceptor;
import com.tbs.sql.dialect.*;
import com.tbs.sql.dsl.IEntityQueryWrapper;
import com.tbs.sql.dsl.impl.SimpleEntityQueryWrapper;
import com.tbs.sql.i18n.SqlMessageSourceProvider;
import com.tbs.sql.interceptor.SqlAutoFillInterceptor;
import com.tbs.sql.interceptor.SqlLogicDeleteIntercepter;
import com.tbs.sql.mapper.impl.FetchMapper;
import com.tbs.sql.order.impl.AscStaticOrder;
import com.tbs.sql.order.impl.DescStaticOrder;
import com.tbs.sql.order.impl.OrderedModelOrderImpl;
import com.tbs.sql.properties.SqlProperty;
import com.tbs.sql.service.BatchUpdateExecutor;
import com.tbs.sql.service.QueryEngine;
import com.tbs.sql.util.TransactionUtil;
import jakarta.annotation.Resource;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.session.SqlSessionFactory;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Scope;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.EnableTransactionManagement;

import java.util.List;

/**
 * SQL模块自动配置类，负责注册和配置SQL框架的所有核心组件。
 *
 * <p>该类是TBS SQL框架的核心配置类，通过Spring Boot的自动配置机制，
 * 注册并配置SQL查询引擎、组装器、拦截器、日志记录器等核心组件。</p>
 *
 * <h3>主要功能</h3>
 * <ul>
 *   <li>注册SQL查询引擎 {@link QueryEngine}</li>
 *   <li>注册批量更新执行器 {@link BatchUpdateExecutor}</li>
 *   <li>注册SQL组装器 {@link ISqlAssembler}</li>
 *   <li>注册实体查询包装器 {@link IEntityQueryWrapper}</li>
 *   <li>注册 DataSource 装饰与 JDBC 执行拦截配置 {@link DataSourceDecorationConfiguration}</li>
 *   <li>配置自动填充值拦截器 {@link SqlAutoFillInterceptor}</li>
 *   <li>启动期校验 MyBatis 下划线转驼峰开关</li>
 *   <li>启动期写入默认 fetchSize（用户未显式设置时）</li>
 *   <li>注册排序策略Bean</li>
 * </ul>
 *
 * <h3>配置说明</h3>
 * <p>需要在 {@code application.yml} 中配置以下属性：</p>
 * <pre>{@code
 * tbs:
 *   sql:
 *     enable-datasource-intercept: true        # 启用 DataSource 装饰与 JDBC 执行拦截
 *     log-sql: true                            # 输出全量 SQL 执行日志
 *     slow-sql-threshold-millis: 2000          # 慢 SQL 告警阈值（毫秒）
 * }</pre>
 *
 * <h3>使用场景</h3>
 * <ul>
 *   <li>在Spring Boot应用中自动配置SQL框架</li>
 *   <li>通过 {@link com.tbs.sql.annotation.core.EnableTbsSql} 注解启用</li>
 * </ul>
 *
 * <h3>注意事项</h3>
 * <ul>
 *   <li>需要配合 {@link com.tbs.sql.annotation.core.EnableTbsSql} 注解使用</li>
 *   <li>拦截器可以通过配置属性控制是否启用</li>
 *   <li>实体查询包装器使用原型作用域，每次请求都会创建新实例</li>
 * </ul>
 *
 * @author abstergo
 * @since 2.0.0
 * @see QueryEngine
 * @see ISqlAssembler
 * @see com.tbs.sql.annotation.core.EnableTbsSql
 */
@AutoConfiguration
@EnableConfigurationProperties(SqlProperty.class)
@EnableTransactionManagement
@MapperScan(basePackages = "com.tbs.sql.mapper", annotationClass = Mapper.class)
@Import(DataSourceDecorationConfiguration.class)
public class SqlAutoConfiguration {

    @Resource
    SqlProperty sqlProperty;

    /**
     * 注册 sql 模块消息源，使 datasource.intercept.* 拒绝文案可被全局 MessageSource 解析。
     */
    @Bean
    public SqlMessageSourceProvider sqlMessageSourceProvider() {
        return new SqlMessageSourceProvider();
    }

    @Bean
    FetchMapper fetchMapper() { return new FetchMapper(); }

    /**
     * 注册方言注册表，收集容器内全部 {@link SqlDialectProvider} 实现，支持多方言并存。
     *
     * @param providers 方言提供者列表
     * @return 方言注册表
     */
    @Bean
    public SqlDialectRegistry sqlDialectRegistry(List<SqlDialectProvider> providers) {
        return new SqlDialectRegistry(providers);
    }

    /**
     * 注册数据源标识与方言名称映射，默认读取配置属性。
     *
     * @param sqlProperty SQL 模块配置属性
     * @return 数据源与方言映射
     */
    @Bean
    @ConditionalOnMissingBean(SqlSourceDialectMapping.class)
    public SqlSourceDialectMapping sqlSourceDialectMapping(SqlProperty sqlProperty) {
        return new PropertySqlSourceDialectMapping(sqlProperty);
    }

    /**
     * 注册方言解析器，按数据源标识选择对应方言与组装器。
     *
     * @param registry 方言注册表
     * @param mapping  数据源与方言映射
     * @return 方言解析器
     */
    @Bean
    public SqlDialectResolver sqlDialectResolver(SqlDialectRegistry registry, SqlSourceDialectMapping mapping) {
        return new SqlDialectResolver(registry, mapping);
    }

    /**
     * 注册 SQL 查询引擎，使用方言解析器按当前数据源动态选择方言。
     *
     * @param dialectResolver 方言解析器
     * @return SQL 查询引擎
     */
    @Bean
    public QueryEngine queryEngine(SqlDialectResolver dialectResolver) {
        return new QueryEngine(dialectResolver, sqlProperty);
    }

    /**
     * 注册批量更新执行器，供 {@code GenericMapper} 的批量更新 default 方法与直接注入使用。
     *
     * @param sqlSessionFactory MyBatis 会话工厂
     * @return 批量更新执行器
     */
    @Bean
    public BatchUpdateExecutor batchUpdateExecutor(SqlSessionFactory sqlSessionFactory) {
        return new BatchUpdateExecutor(sqlSessionFactory);
    }

    @Bean
    public TransactionUtil transactionUtil(PlatformTransactionManager transactionManager) {
        return new TransactionUtil(transactionManager);
    }

    @Bean
    @ConditionalOnProperty(name = "tbs.sql.enable-full-table-update-block", havingValue = "true")
    JdbcExecutionInterceptor fullTableUpdateBlockInterceptor() {
        return new FullTableUpdateBlockInterceptor();
    }

    @Bean
    SqlAutoFillInterceptor autoFillInterceptor() { return new SqlAutoFillInterceptor(); }

    @Bean
    SqlLogicDeleteIntercepter sqlLogicDeleteIntercepter() {
        return new SqlLogicDeleteIntercepter();
    }

    /**
     * 校验 MyBatis 下划线转驼峰开关，关闭时启动即中断。
     *
     * <p>框架生成的 SQL 均带属性名别名，不依赖该开关；手写 {@code @Select} 语句没有别名，
     * 依赖它把下划线列名映射回驼峰属性。开关关闭不会报错，只会让字段静默为 null，
     * 因此在启动期提前暴露。该校验为启动期断言，不面向接口调用方，故不做国际化。</p>
     *
     * @param sqlSessionFactory MyBatis 会话工厂
     * @return 所有单例初始化完成后执行的校验器
     */
    @Bean
    SmartInitializingSingleton mybatisNamingSwitchValidator(SqlSessionFactory sqlSessionFactory) {
        return () -> AssertUtil.isTrue(!sqlSessionFactory.getConfiguration().isMapUnderscoreToCamelCase(),
            "MyBatis配置map-underscore-to-camel-case必须为true，否则手写SQL的下划线列名无法映射到实体属性");
    }

    /**
     * 启动期写入默认 fetchSize，消除 Oracle JDBC 驱动默认 fetchSize=10
     * 在大结果集查询时的网络往返放大。
     *
     * <p>仅当用户未通过 {@code mybatis.configuration.default-fetch-size} 显式设置
     * （{@code Configuration.getDefaultFetchSize()} 为 null）时写入配置值；
     * 配置为 {@code null} 或非正数时不干预。</p>
     *
     * @param sqlSessionFactory MyBatis 会话工厂
     * @return 所有单例初始化完成后执行的写入器
     */
    @Bean
    SmartInitializingSingleton mybatisDefaultFetchSizeInitializer(SqlSessionFactory sqlSessionFactory) {
        return () -> {
            Integer fetchSize = sqlProperty.getDefaultFetchSize();
            if (fetchSize == null || fetchSize <= 0) {
                return;
            }
            Configuration configuration = sqlSessionFactory.getConfiguration();
            if (configuration.getDefaultFetchSize() == null) {
                configuration.setDefaultFetchSize(fetchSize);
            }
        };
    }

    @Bean(OrderConstants.ASC) public AscStaticOrder ascOrder() { return new AscStaticOrder(); }
    @Bean(OrderConstants.DESC) public DescStaticOrder descOrder() { return new DescStaticOrder(); }
    @Bean(OrderConstants.ORDERED_MODEL) public OrderedModelOrderImpl orderedModelOrderImpl() { return new OrderedModelOrderImpl(); }

    @Bean @Scope("prototype")
    IEntityQueryWrapper entityWrapper() { return new SimpleEntityQueryWrapper(); }
}
