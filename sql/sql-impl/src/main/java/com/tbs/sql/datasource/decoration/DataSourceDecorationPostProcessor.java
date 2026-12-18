package com.tbs.sql.datasource.decoration;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.datasource.context.IDatasourceProxyDecorator;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeansException;
import org.springframework.beans.factory.BeanFactoryAware;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * DataSource 装饰后置处理器：在 Bean 初始化后将选中的 {@link DataSource}
 * 交给容器内的 {@link IDatasourceProxyDecorator} 链装饰，装饰器可插拔替换。
 *
 * <h3>目标选取策略（运行时判定）</h3>
 * <ul>
 *   <li>容器内唯一 DataSource Bean：装饰该 Bean</li>
 *   <li>存在多个候选：仅装饰标注 {@code @Primary} 的 Bean</li>
 *   <li>多个候选且无 Primary：跳过装饰并告警（不猜测、不误伤次要数据源）</li>
 * </ul>
 *
 * <h3>装饰流程</h3>
 * <ol>
 *   <li>用 {@link NamedDataSource} 携带目标 Bean 名称，供装饰器读取；</li>
 *   <li>按 {@code Ordered}/{@code @Order} 顺序调用全部装饰器，前一个输出作为下一个输入；</li>
 *   <li>容器内无装饰器时跳过装饰，返回原 Bean。</li>
 * </ol>
 *
 * <h3>防御策略</h3>
 * <ul>
 *   <li>非 DataSource Bean 与已装饰的 Bean 直接跳过，保证装饰幂等</li>
 *   <li>装饰器经 {@link ObjectProvider} 惰性解析，避开装配期用户 Bean 未实例化问题</li>
 *   <li>本处理器由 {@code DataSourceDecorationConfiguration} 以 static {@code @Bean}
 *       注册，确保早于任何单例实例化完成注册，装饰不会漏掉目标 Bean</li>
 * </ul>
 *
 * @author abstergo
 * @since 1.0.0
 * @see IDatasourceProxyDecorator
 */
@Slf4j
public class DataSourceDecorationPostProcessor implements BeanPostProcessor, BeanFactoryAware {

    /**
     * 数据源装饰器提供者，惰性解析并按顺序返回全部装饰器
     */
    private final ObjectProvider<IDatasourceProxyDecorator> decoratorProvider;

    /**
     * Bean 工厂，用于运行时解析 DataSource 候选
     */
    private ConfigurableListableBeanFactory beanFactory;

    /**
     * 多候选无 Primary 的告警去重标记
     */
    private final AtomicBoolean ambiguousWarned = new AtomicBoolean(false);

    /**
     * 携带 Bean 名称的数据源委托包装，供装饰器读取目标 Bean 名称。
     *
     * <p>继承 {@link DelegatingDataSource} 以兼容既有解包链路（路由校验器会逐层解包）。</p>
     *
     * @author abstergo
     * @since 1.0.0
     */
    @Getter
    public static final class NamedDataSource extends DelegatingDataSource {

        /**
         * 目标 DataSource Bean 名称
         */
        private final String beanName;

        /**
         * 构造带名称的数据源委托包装。
         *
         * @param targetDataSource 目标数据源
         * @param beanName         目标 Bean 名称
         */
        public NamedDataSource(DataSource targetDataSource, String beanName) {
            super(targetDataSource);
            this.beanName = beanName;
        }
    }

    /**
     * 构造装饰后置处理器。
     *
     * @param decoratorProvider 数据源装饰器提供者
     */
    public DataSourceDecorationPostProcessor(ObjectProvider<IDatasourceProxyDecorator> decoratorProvider) {
        this.decoratorProvider = decoratorProvider;
    }

    @Override
    public Object postProcessAfterInitialization(Object bean, String beanName) throws BeansException {
        if (!(bean instanceof DataSource) || bean instanceof TbsDataSourceDecorator
                || bean instanceof NamedDataSource) {
            return bean;
        }
        if (!shouldDecorate(beanName)) {
            return bean;
        }
        List<IDatasourceProxyDecorator> decorators = decoratorProvider.orderedStream().toList();
        if (decorators.isEmpty()) {
            return bean;
        }
        DataSource named = new NamedDataSource((DataSource) bean, beanName);
        DataSource decorated = named;
        for (IDatasourceProxyDecorator decorator : decorators) {
            DataSource next = decorator.decorate(decorated);
            AssertUtil.notNull(next, "数据源代理装饰器 {0} 返回了空数据源", decorator.getClass().getName());
            decorated = next;
        }
        return decorated == named ? bean : decorated;
    }

    @Override
    public void setBeanFactory(org.springframework.beans.factory.BeanFactory beanFactory) throws BeansException {
        this.beanFactory = (ConfigurableListableBeanFactory) beanFactory;
    }

    /**
     * 判定给定 Bean 是否为应被装饰的数据源目标。
     *
     * @param beanName 候选 Bean 名称
     * @return true 表示应装饰
     */
    private boolean shouldDecorate(String beanName) {
        if (beanFactory == null) {
            return false;
        }
        String[] candidates = beanFactory.getBeanNamesForType(DataSource.class, true, false);
        if (candidates.length == 0) {
            return false;
        }
        if (candidates.length == 1) {
            return candidates[0].equals(beanName);
        }
        for (String candidate : candidates) {
            BeanDefinition definition = beanFactory.getBeanDefinition(candidate);
            if (definition.isPrimary() && candidate.equals(beanName)) {
                return true;
            }
        }
        if (ambiguousWarned.compareAndSet(false, true)) {
            log.warn("容器内存在多个 DataSource Bean 且未标注 @Primary，跳过 DataSource 装饰与 JDBC 执行拦截，candidates={}",
                    Arrays.toString(candidates));
        }
        return false;
    }
}
