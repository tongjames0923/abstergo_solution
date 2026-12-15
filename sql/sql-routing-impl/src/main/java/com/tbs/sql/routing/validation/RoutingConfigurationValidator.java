package com.tbs.sql.routing.validation;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.datasource.decoration.TbsDataSourceDecorator;
import com.tbs.sql.dialect.SqlDialectResolver;
import com.tbs.sql.routing.datasource.RoutingDataSource;
import com.tbs.sql.routing.datasource.RoutingDataSourceRegistry;
import com.tbs.sql.routing.datasource.RoutingSourceTarget;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.util.Arrays;

/**
 * 多数据源路由启动校验器：校验默认数据源包装与所有已注册源的方言映射可解析。
 *
 * <p>在所有单例就绪后执行，任一校验失败直接中断启动并输出国际化错误。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
public class RoutingConfigurationValidator implements SmartInitializingSingleton {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(RoutingConfigurationValidator.class);

    /**
     * Spring 上下文
     */
    private final ApplicationContext applicationContext;

    /**
     * 路由数据源注册表
     */
    private final RoutingDataSourceRegistry registry;

    /**
     * 方言解析器
     */
    private final SqlDialectResolver dialectResolver;

    /**
     * 构造启动校验器。
     *
     * @param applicationContext Spring 上下文
     * @param registry           路由数据源注册表
     * @param dialectResolver    方言解析器
     */
    public RoutingConfigurationValidator(ApplicationContext applicationContext,
                                         RoutingDataSourceRegistry registry,
                                         SqlDialectResolver dialectResolver) {
        AssertUtil.notNull(applicationContext, "Spring上下文不能为空");
        AssertUtil.notNull(registry, "路由数据源注册表不能为空");
        AssertUtil.notNull(dialectResolver, "方言解析器不能为空");
        this.applicationContext = applicationContext;
        this.registry = registry;
        this.dialectResolver = dialectResolver;
    }

    /**
     * 所有单例就绪后执行校验。
     */
    @Override
    public void afterSingletonsInstantiated() {
        validateDefaultDataSource();
        validateDialects();
        log.debug("路由配置校验通过：sourceIds={}, defaultDialectResolved={}",
            registry.sourceIds(), dialectResolver.resolve(null).getDialectName());
    }

    /**
     * 校验容器中默认数据源 Bean 数量与路由包装链。
     */
    private void validateDefaultDataSource() {
        String[] dataSourceBeanNames = applicationContext.getBeanNamesForType(DataSource.class, true, false);
        if (dataSourceBeanNames.length == 0) {
            fail("sql.routing.datasource.missing");
        }
        if (dataSourceBeanNames.length > 1) {
            fail("sql.routing.datasource.multiple", Arrays.toString(dataSourceBeanNames));
        }
        if (!"dataSource".equals(dataSourceBeanNames[0])) {
            fail("sql.routing.datasource.name-required", dataSourceBeanNames[0]);
        }
        DataSource current = applicationContext.getBean("dataSource", DataSource.class);
        boolean routed = false;
        for (int depth = 0; depth < 8 && current != null; depth++) {
            if (current instanceof RoutingDataSource) {
                routed = true;
                break;
            }
            if (current instanceof TbsDataSourceDecorator decorator) {
                current = decorator.getTargetDataSource();
            } else if (current instanceof DelegatingDataSource delegating) {
                current = delegating.getTargetDataSource();
            } else {
                break;
            }
        }
        if (!routed) {
            fail("sql.routing.datasource.not-routed");
        }
        log.debug("默认数据源路由包装校验通过：beanName=dataSource");
    }

    /**
     * 校验默认数据源与全部副数据源的方言可解析。
     */
    private void validateDialects() {
        log.debug("默认数据源方言解析结果：dialect={}", dialectResolver.resolve(null).getDialectName());
        for (RoutingSourceTarget target : registry.targets()) {
            log.debug("副数据源方言解析结果：sourceId={}, dialect={}",
                target.getSourceId(), dialectResolver.resolve(target.getSourceId()).getDialectName());
        }
    }

    /**
     * 抛出国际化断言异常。
     *
     * @param i18nKey 国际化资源键
     * @param params  资源参数
     */
    private static void fail(String i18nKey, Object... params) {
        AssertUtil.isTrue(true).i18n(i18nKey, params).throwIt();
    }
}
