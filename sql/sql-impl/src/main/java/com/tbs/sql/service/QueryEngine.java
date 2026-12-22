package com.tbs.sql.service;

import cn.hutool.extra.spring.SpringUtil;
import com.tbs.common.IStartup;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.BeanUtil;
import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.builder.EntitySqlDriver;
import com.tbs.sql.builder.ISqlBuildContext;
import com.tbs.sql.builder.SqlDriver;
import com.tbs.sql.criteria.IPage;
import com.tbs.sql.criteria.IQueryCriteria;
import com.tbs.sql.datasource.context.SqlSourceContext;
import com.tbs.sql.dialect.ResolvedSqlDialect;
import com.tbs.sql.dialect.SqlDialect;
import com.tbs.sql.dialect.SqlDialectResolver;
import com.tbs.sql.dsl.IEntityQueryWrapper;
import com.tbs.sql.dsl.IQueryBuilder;
import com.tbs.sql.interceptor.SqlComposeInterceptor;
import com.tbs.sql.mapper.impl.ConditionBuilder;
import com.tbs.sql.mapper.impl.FetchMapper;
import com.tbs.sql.metadata.EntityMetadataExtractor;
import com.tbs.sql.model.limit.LimitModel;
import com.tbs.sql.model.order.OrderInfo;
import com.tbs.sql.model.query.SqlQueryData;
import com.tbs.sql.model.where.WhereCompose;
import com.tbs.sql.properties.SqlProperty;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;

import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * SQL查询引擎（原 QueryUtil）
 *
 * @author abstergo
 * @since 2.0.0
 */
@Slf4j
public class QueryEngine implements IStartup, IQueryEngine, Ordered {

    @Getter
    private static volatile QueryEngine instance;

    /**
     * 实体缓存，避免重复创建实体对象。
     */
    private static final Map<Class<?>, Object> entityCache = new ConcurrentHashMap<>(32);
    private final SqlDialect dialect;
    private final SqlProperty sqlProperty;
    private final ISqlAssembler sqlAssembler;
    private final SqlDialectResolver dialectResolver;
    private final Map<Class<?>, List<OrderFieldMetadata>> orderFieldCache = new ConcurrentHashMap<>(16);
    private static final Map<String, com.tbs.sql.order.IQueryOrderBy> ORDER_BEAN_CACHE = new ConcurrentHashMap<>(8);

    /**
     * 排序字段元数据，缓存注解信息避免重复反射。
     */
    /**
     * 排序字段元数据
     * <p>
     * 封装单个参与排序的字段描述，供排序解析阶段关联「Java 字段、所属排序 Bean 名称、映射后的列名」三者关系。
     * </p>
     *
     * @param field         排序字段对应的 Java 反射字段
     * @param orderBeanName 字段隶属的排序 Bean 名称
     * @param mappedName    字段映射后的数据库列名（或排序目标名）
     */
    private static class OrderFieldMetadata {
        /**
         * 排序字段对应的 Java 反射字段
         */
        final Field field;
        /**
         * 字段隶属的排序 Bean 名称
         */
        final String orderBeanName;
        /**
         * 字段映射后的数据库列名（或排序目标名）
         */
        final String mappedName;

        OrderFieldMetadata(Field field, String orderBeanName, String mappedName) {
            this.field = field;
            this.orderBeanName = orderBeanName;
            this.mappedName = mappedName;
        }
    }
    /**
     * SQL WHERE 条件拦截器链：启动前保持空列表，启动完成后由 {@link #startUp()} 替换为排序后的完整链
     */
    private volatile List<SqlComposeInterceptor> interceptors = new ArrayList<>(0);

    /**
     * 构造函数，使用方言解析器按数据源动态选择方言与组装器。
     *
     * @param dialectResolver 方言解析器
     * @param sqlProperty     SQL配置属性
     */
    public QueryEngine(SqlDialectResolver dialectResolver, SqlProperty sqlProperty) {
        AssertUtil.notNull(dialectResolver, "方言解析器不能为空");
        this.dialectResolver = dialectResolver;
        this.sqlProperty = sqlProperty;
        this.dialect = null;
        this.sqlAssembler = null;
        instance = this;
    }

    /**
     * 构造函数，初始化固定方言的SQL查询引擎。
     *
     * @param dialect SQL方言，用于处理不同数据库的SQL语法差异
     * @param sqlProperty SQL配置属性
     * @param sqlAssembler SQL组装器，用于组装SQL语句
     */
    public QueryEngine(SqlDialect dialect, SqlProperty sqlProperty, ISqlAssembler sqlAssembler) {
        this.dialect = dialect;
        this.sqlProperty = sqlProperty;
        this.sqlAssembler = sqlAssembler;
        this.dialectResolver = null;
        instance = this;
    }

    // ==================== 实体包装器工厂方法 ====================

    /**
     * 创建实体查询包装器，使用自定义实体供应商。
     *
     * @param clazz 实体类类型
     * @param entity 实体供应商，用于创建实体对象
     * @param <T> 实体类型
     * @return 实体查询包装器实例
     */
    @SuppressWarnings("unchecked")
    public static final <T> IEntityQueryWrapper<T> getEntityQueryWrapper(Class<T> clazz, java.util.function.Supplier<T> entity) {
        try {
            IEntityQueryWrapper<T> entityWrapper = SpringUtil.getBean(IEntityQueryWrapper.class);
            return entityWrapper.makeQueryable((T)entityCache.computeIfAbsent(clazz, k -> entity.get()));
        } catch (Exception e) {
            AssertUtil.throwError(() -> new FormattedRuntimeException(e, "Failed to create entity wrapper for class: {}", clazz.getName()));
        }
        return null;
    }

    /**
     * 创建实体查询包装器，使用默认实体创建方式。
     *
     * @param clazz 实体类类型
     * @param <T> 实体类型
     * @return 实体查询包装器实例
     */
    public static final <T> IEntityQueryWrapper<T> getEntityQueryWrapper(Class<T> clazz) {
        try {
            return getEntityQueryWrapper(clazz, () -> BeanUtil.buildByEmptyArgs(clazz));
        } catch (Exception e) {
            AssertUtil.throwError(() -> new FormattedRuntimeException("Failed to create entity wrapper for class: {}", clazz.getName()));
        }
        return null;
    }

    /**
     * 创建实体查询包装器，使用现有实体对象。
     *
     * @param entity 实体对象
     * @param <T> 实体类型
     * @return 实体查询包装器实例
     */
    @SuppressWarnings("unchecked")
    public static final <T> IEntityQueryWrapper<T> getEntityQueryWrapper(T entity) {
        return getEntityQueryWrapper((Class<T>) entity.getClass(), () -> entity);
    }

    // ==================== 生命周期 ====================

    /**
     * 启动顺序：最高优先级，保证依赖数据库的启动任务执行前 QueryEngine 已就绪。
     *
     * @return 启动顺序值
     */
    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void startUp() throws RuntimeException {
        try {
            Collection<SqlComposeInterceptor> interceptorBeans =
                SpringUtil.getBeansOfType(SqlComposeInterceptor.class).values();
            List<SqlComposeInterceptor> sortedInterceptors = new ArrayList<>(interceptorBeans);
            sortedInterceptors.sort(Comparator.comparingInt(SqlComposeInterceptor::getOrder));
            this.interceptors = sortedInterceptors;
            log.info("SQL QueryEngine 初始化完成，SQL拦截器数={}", sortedInterceptors.size());
        } catch (Exception e) {
            log.error("获取SQL拦截器失败", e);
        }
        instance = this;
    }

    // ==================== 核心SQL构建 ====================

    /**
     * 使用当前数据源对应的方言和组装器驱动SQL生成。
     *
     * @param context SQL构建上下文
     * @param driver SQL驱动器
     * @return 生成的SQL语句
     */
    public String driveSql(ISqlBuildContext context, SqlDriver driver) {
        AssertUtil.notNull(driver, "查询驱动器不可为空");
        return driveSql(context, driver.getSqlQueryData(context));
    }

    /**
     * 使用已提取的查询数据驱动SQL生成，避免动态查询条件重复提取。
     *
     * @param context SQL构建上下文
     * @param data    已提取的查询数据
     * @return 生成的SQL语句
     */
    public String driveSql(ISqlBuildContext context, SqlQueryData data) {
        String dataSourceId = resolveDataSourceId(context, data);
        ResolvedSqlDialect resolved = dialectResolver != null
            ? dialectResolver.resolve(dataSourceId)
            : new ResolvedSqlDialect(null, this.dialect, this.sqlAssembler);
        AssertUtil.notNull(resolved.getDialect(), "SQL方言不能为空");
        AssertUtil.notNull(resolved.getAssembler(), "SQL组装器不能为空");
        log.debug("SQL查询方言路由：entityClass={}, dataSourceId={}, dialect={}, assembler={}",
            context == null || context.getEntityClass() == null ? null : context.getEntityClass().getName(),
            dataSourceId == null ? "default" : dataSourceId,
            resolved.getDialectName() == null ? resolved.getDialect().getClass().getName() : resolved.getDialectName(),
            resolved.getAssembler().getClass().getName());
        return SqlSourceContext.callWith(dataSourceId,
            () -> assembleSelectSql(resolved.getDialect(), resolved.getAssembler(), context, data));
    }

    /**
     * 使用指定方言和组装器驱动SQL生成。
     *
     * @param dialect SQL方言
     * @param assembler SQL组装器
     * @param context SQL构建上下文
     * @param queryDriver SQL驱动器
     * @return 生成的SQL语句
     */
    public String driveSql(SqlDialect dialect, ISqlAssembler assembler, ISqlBuildContext context, SqlDriver queryDriver) {
        AssertUtil.notNull(queryDriver, "查询驱动器不可为空");
        SqlQueryData data = queryDriver.getSqlQueryData(context);
        String dataSourceId = resolveDataSourceId(context, data);
        log.debug("SQL查询显式方言路由：entityClass={}, dataSourceId={}, dialect={}, assembler={}",
            context == null || context.getEntityClass() == null ? null : context.getEntityClass().getName(),
            dataSourceId == null ? "default" : dataSourceId,
            dialect == null ? null : dialect.getClass().getName(),
            assembler == null ? null : assembler.getClass().getName());
        return SqlSourceContext.callWith(dataSourceId,
            () -> assembleSelectSql(dialect, assembler, context, data));
    }

    /**
     * 按指定方言与组装器组装查询语句。
     *
     * @param dialect    SQL方言
     * @param assembler  SQL组装器
     * @param context    SQL构建上下文
     * @param data       查询数据
     * @return 生成的SQL语句
     */
    private String assembleSelectSql(SqlDialect dialect, ISqlAssembler assembler, ISqlBuildContext context,
                                     SqlQueryData data) {
        String selectSql = dialect.getSelectExtractor().extract(data.getSelectInfo());
        String whereSql = dialect.getWhereExtractor().extract(intercept(data.getSqlWhereInfo(), context),
            context.getSqlParams());
        String orderSql = dialect.getOrderExtractor().extract(data.getSqlOrders());
        String groupSql = dialect.getGroupExtractor().extract(data.getSqlGroups());
        String limitSql = dialect.getLimitExtractor().extract(data.getSqlLimit());
        String sql = assembler.assembleSelectSql(selectSql, whereSql, orderSql, groupSql, limitSql);
        log.debug("SQL组装完成：dialect={}, select={}, where={}, order={}, group={}, limit={}, sql={}",
            dialect.getClass().getName(), selectSql, whereSql, orderSql, groupSql, limitSql, sql);
        return sql;
    }

    /**
     * 解析本次查询对应的数据源标识：优先查询模型上的解析结果，其次实体元数据，最后回退当前线程上下文。
     *
     * <p>供取数执行层在获取连接前绑定路由上下文使用。</p>
     *
     * @param context SQL构建上下文
     * @param data    查询数据
     * @return 数据源标识，无法确定时返回 null
     */
    public String resolveDataSourceId(ISqlBuildContext context, SqlQueryData data) {
        if (data != null && data.getSelectInfo() != null) {
            String selectSourceId = data.getSelectInfo().getDataSourceId();
            if (selectSourceId != null && !selectSourceId.trim().isEmpty()) {
                return selectSourceId.trim();
            }
        }
        if (context != null) {
            String entitySourceId = EntityMetadataExtractor.resolveDataSourceId(context.getEntityClass());
            if (entitySourceId != null) {
                return entitySourceId;
            }
        }
        return SqlSourceContext.current();
    }

    // ==================== 内部方法 ====================

    /**
     * 执行拦截器链处理。
     *
     * @param compose WHERE条件组合
     * @param entityClass 实体类类型
     * @return 处理后的WHERE条件组合
     */
    private WhereCompose intercept(WhereCompose compose, ISqlBuildContext context) {
        for (SqlComposeInterceptor interceptor : interceptors) {
            compose = interceptor.intercept(compose, context);
        }
        return compose;
    }

    /**
     * 收集查询对象中带注解的字段（复用 FieldMetadataCache 缓存）。
     *
     * @param queryObject 查询对象
     * @return 带注解的字段列表
     */
    private List<Field> collectFields(IQueryCriteria queryObject) {
        return com.tbs.sql.metadata.FieldMetadataCache.collectAnnotatedFields(queryObject.getClass());
    }

    /**
     * 获取字段的索引值。
     *
     * @param field 字段
     * @return 字段索引值，默认为1000
     */
    private int getFieldIndex(Field field) {
        final com.tbs.sql.annotation.condition.QueryIndex annotation = field.getDeclaredAnnotation(com.tbs.sql.annotation.condition.QueryIndex.class);
        return (annotation != null) ? annotation.index() : 1000;
    }

    /**
     * 收集查询对象中带排序注解的字段元数据（带缓存）。
     *
     * @param queryObject 查询对象
     * @return 带排序注解的字段元数据列表
     */
    private List<OrderFieldMetadata> collectOrderFields(IQueryCriteria queryObject) {
        Class<?> clazz = queryObject.getClass();
        return orderFieldCache.computeIfAbsent(clazz, (cla) -> Arrays.stream(cla.getDeclaredFields())
            .filter(field -> field.isAnnotationPresent(com.tbs.sql.annotation.order.QueryOrderField.class))
            .sorted(Comparator.comparingInt(this::getFieldIndex))
            .map(field -> {
                com.tbs.sql.annotation.order.QueryOrderField annotation = field.getDeclaredAnnotation(com.tbs.sql.annotation.order.QueryOrderField.class);
                if (annotation == null || com.tbs.common.util.base.StrUtil.isEmpty(annotation.order()) || com.tbs.common.util.base.StrUtil.isEmpty(annotation.mappedName())) {
                    return null;
                }
                // 缓存的Field会被多线程并发读取，在构建缓存时一次性设置为可访问且不再重置，避免竞态
                field.setAccessible(true);
                return new OrderFieldMetadata(field, annotation.order(), annotation.mappedName());
            })
            .filter(java.util.Objects::nonNull)
            .collect(java.util.stream.Collectors.toList()));
    }

    /**
     * 收集查询对象中的排序信息。
     *
     * @param queryObject 查询对象
     * @return 排序信息列表
     */
    public static List<OrderInfo> collectOrderInfos(IQueryCriteria queryObject) {
        if (getInstance() == null) {
            AssertUtil.throwError(() ->
                new FormattedRuntimeException(I18nUtil.get("sql.engine.not.initialized")));
        }
        // 使用缓存的排序字段元数据，避免重复反射和注解检查
        List<OrderFieldMetadata> metadataList = getInstance().collectOrderFields(queryObject);
        List<OrderInfo> orderInfos = new ArrayList<>(metadataList.size());
        for (OrderFieldMetadata metadata : metadataList) {
            Field field = metadata.field;

            // 缓存中的Field已在构建缓存时设置为可访问，此处直接读取，避免并发切换可访问状态引发竞态
            Object val = null;
            try { val = field.get(queryObject); } catch (IllegalAccessException e) { val = null; log.warn("Error accessing field: {}", field.getName(), e); }
            if (val == null) { log.debug("排序字段 {} 值为null，跳过", field.getName()); continue; }

            OrderInfo info = new OrderInfo();
            // 使用缓存的Bean查找
            com.tbs.sql.order.IQueryOrderBy order = getOrderByBean(metadata.orderBeanName);
            if (order == null) { log.debug("排序Bean为空，跳过 {}", field.getName()); continue; }

            com.tbs.sql.enums.OrderEnum orderEnum = null;
            try { orderEnum = order.orderBy(queryObject, field, metadata.mappedName); } catch (Exception e) { log.warn("Error getting order enum: {}", field.getName(), e); continue; }
            if (orderEnum == null) { log.debug("排序方向为null，跳过 {}", field.getName()); continue; }

            info.setFieldName(metadata.mappedName);
            info.setOrder(orderEnum);
            orderInfos.add(info);
        }
        return orderInfos;
    }

    /**
     * 获取排序策略Bean（带缓存）。
     *
     * @param beanName Bean名称
     * @return 排序策略Bean实例，如果获取失败则返回null
     */
    private static com.tbs.sql.order.IQueryOrderBy getOrderByBean(String beanName) {
        return ORDER_BEAN_CACHE.computeIfAbsent(beanName, name -> {
            try {
                return SpringUtil.getBean(name, com.tbs.sql.order.IQueryOrderBy.class);
            } catch (Exception e) {
                log.warn("Error getting order bean: {}", name, e);
                return null;
            }
        });
    }

    // ==================== IQueryEngine 门面实现 ====================

    /**
     * 按条件对象、分页与实体类型查询列表，编排 SQL 构建与执行取数。
     *
     * @param context     SQL 构建上下文，为 null 时由条件对象构建
     * @param qo          查询条件对象
     * @param page        分页参数，为 null 不分页
     * @param entityClass 实体类型
     * @param <T>         实体类型
     * @return 查询结果列表
     */
    @Override
    public <T> List<T> queryByQO(ISqlBuildContext context, IQueryCriteria qo, IPage page, Class<T> entityClass) {
        if (context == null) {
            context = ConditionBuilder.buildSqlContext(qo);
        }
        AssertUtil.isTrue(!context.isValid()).errorLevel(ErrorLevelEnum.CRITICAL_SYSTEM_ERROR)
            .message("数据上下文环境非法，存在非法导入的数据上下文调用情况。请排查代码调用");
        EntitySqlDriver driver = new EntitySqlDriver();
        driver.setWhereInfo(ConditionBuilder.buildConditions(qo));
        if (page != null) {
            driver.setLimit(new LimitModel(page.from(), page.number()));
        }
        driver.setOrders(collectOrderInfos(qo));
        return SpringUtil.getBean(FetchMapper.class).fetch(context, driver, entityClass);
    }

    /**
     * 按条件对象统计记录数，编排 SQL 构建与执行统计。
     *
     * @param context SQL 构建上下文，为 null 时由条件对象构建
     * @param qo      查询条件对象
     * @param entity  实体类型
     * @param <T>     实体类型
     * @return 符合条件的记录数
     */
    @Override
    public <T> Integer countByQO(ISqlBuildContext context, IQueryCriteria qo, Class<T> entity) {
        if (context == null) {
            context = ConditionBuilder.buildSqlContext(qo);
        }
        AssertUtil.isTrue(!context.isValid()).errorLevel(ErrorLevelEnum.CRITICAL_SYSTEM_ERROR)
            .message("数据上下文环境非法，存在非法导入的数据上下文调用情况。请排查代码调用");
        EntitySqlDriver driver = new EntitySqlDriver();
        driver.setWhereInfo(ConditionBuilder.buildConditions(qo));
        return SpringUtil.getBean(FetchMapper.class).count(context, driver);
    }

    /**
     * 按实体类型获取查询构建器。
     *
     * @param entityClass 实体类型
     * @param <T>         实体类型
     * @return 查询构建器
     */
    @Override
    public <T> IQueryBuilder<T> query(Class<T> entityClass) {
        return getEntityQueryWrapper(entityClass).query();
    }

    /**
     * 按实体对象获取查询构建器。
     *
     * @param entity 实体对象
     * @param <T>    实体类型
     * @return 查询构建器
     */
    @Override
    public <T> IQueryBuilder<T> query(T entity) {
        return getEntityQueryWrapper(entity).query();
    }
}
