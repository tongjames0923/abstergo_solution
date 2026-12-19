package com.tbs.sql.dialect;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.datasource.context.SqlSourceContext;
import com.tbs.sql.metadata.EntityMetadataExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 方言解析器：根据数据源标识从注册表中选择对应方言与组装器。
 *
 * <p>解析优先级：数据源标识映射的方言名 → 默认方言名 → 注册表唯一方言实现。
 * 存在多个方言实现且未配置映射时中断执行，避免静默使用错误方言生成 SQL。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlDialectRegistry
 * @see SqlSourceDialectMapping
 */
public class SqlDialectResolver {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(SqlDialectResolver.class);

    /**
     * 方言注册表
     */
    private final SqlDialectRegistry registry;

    /**
     * 数据源与方言映射
     */
    private final SqlSourceDialectMapping mapping;

    /**
     * 构造方言解析器。
     *
     * @param registry 方言注册表，不能为 null
     * @param mapping  数据源与方言映射，不能为 null
     */
    public SqlDialectResolver(SqlDialectRegistry registry, SqlSourceDialectMapping mapping) {
        AssertUtil.notNull(registry, "SQL方言注册表不能为空");
        AssertUtil.notNull(mapping, "SQL数据源方言映射不能为空");
        this.registry = registry;
        this.mapping = mapping;
    }

    /**
     * 解析指定数据源标识对应的方言与组装器。
     *
     * @param dataSourceId 数据源标识，可为 null 或空白表示默认数据源
     * @return 方言解析结果
     */
    public ResolvedSqlDialect resolve(String dataSourceId) {
        return resolveInternal(dataSourceId, true);
    }

    /**
     * 按实体类解析对应方言与组装器。
     *
     * @param entityClass 实体类类型，可为 null
     * @return 方言解析结果
     */
    public ResolvedSqlDialect resolveForEntity(Class<?> entityClass) {
        String dataSourceId = EntityMetadataExtractor.resolveDataSourceId(entityClass);
        log.debug("按实体解析SQL方言：entityClass={}, dataSourceId={}",
            entityClass == null ? null : entityClass.getName(),
            dataSourceId == null ? "default" : dataSourceId);
        return resolveInternal(dataSourceId, true);
    }

    /**
     * 按当前线程绑定的数据源标识解析方言与组装器。
     *
     * @return 方言解析结果
     */
    public ResolvedSqlDialect current() {
        return resolveInternal(SqlSourceContext.current(), true);
    }

    /**
     * 获取当前线程数据源对应的方言实例（不输出解析日志，供标识符渲染等高频路径使用）。
     *
     * @return SQL 方言实例
     */
    public SqlDialect currentDialect() {
        return resolveInternal(SqlSourceContext.current(), false).getDialect();
    }

    /**
     * 获取当前线程数据源对应的 SQL 组装器。
     *
     * @return SQL 组装器
     */
    public ISqlAssembler currentAssembler() {
        return current().getAssembler();
    }

    /**
     * 执行方言解析。
     *
     * @param dataSourceId    数据源标识，可为 null 或空白
     * @param verbose         true 时输出解析过程调试日志
     * @return 方言解析结果
     */
    private ResolvedSqlDialect resolveInternal(String dataSourceId, boolean verbose) {
        String sourceId = normalize(dataSourceId);
        String mappedDialect = sourceId == null ? null : normalize(mapping.dialectName(sourceId));
        String defaultDialect = normalize(mapping.defaultDialectName());
        if (mappedDialect != null) {
            ResolvedSqlDialect resolved = registry.require(mappedDialect);
            logResolved(sourceId, mappedDialect, defaultDialect, resolved, "mapping", verbose);
            return resolved;
        }
        if (defaultDialect != null) {
            ResolvedSqlDialect resolved = registry.require(defaultDialect);
            logResolved(sourceId, mappedDialect, defaultDialect, resolved, "default", verbose);
            return resolved;
        }
        ResolvedSqlDialect single = registry.singleOrNull();
        if (single != null) {
            logResolved(sourceId, null, null, single, "single", verbose);
            return single;
        }
        if (registry.size() == 0) {
            if (verbose) {
                log.debug("解析SQL方言失败：未注册任何SqlDialectProvider，dataSourceId={}",
                    sourceId == null ? "default" : sourceId);
            }
            fail("sql.dialect.provider.empty");
        }
        if (verbose) {
            log.debug("解析SQL方言失败：存在多个方言实现且无映射，dataSourceId={}, mappedDialect={}, "
                    + "defaultDialect={}, registeredDialects={}",
                sourceId == null ? "default" : sourceId, mappedDialect, defaultDialect, registry.dialectNames());
        }
        fail("sql.dialect.mapping.missing",
            sourceId == null ? "default" : sourceId, registry.dialectNames());
        return null;
    }

    /**
     * 输出方言解析完成日志。
     *
     * @param sourceId       数据源标识
     * @param mappedDialect  映射方言名
     * @param defaultDialect 默认方言名
     * @param resolved       解析结果
     * @param source         选取来源标识
     * @param verbose        是否输出
     */
    private void logResolved(String sourceId, String mappedDialect, String defaultDialect,
                             ResolvedSqlDialect resolved, String source, boolean verbose) {
        if (!verbose) {
            return;
        }
        log.debug("解析SQL方言完成：dataSourceId={}, mappedDialect={}, defaultDialect={}, selectedDialect={}, "
                + "source={}, dialectClass={}, assemblerClass={}",
            sourceId == null ? "default" : sourceId, mappedDialect, defaultDialect, resolved.getDialectName(),
            source, resolved.getDialect().getClass().getName(),
            resolved.getAssembler().getClass().getName());
    }

    /**
     * 归一化文本。
     *
     * @param value 原始值
     * @return 去首尾空白后的值，空白返回 null
     */
    private static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * 抛出国际化断言异常。
     *
     * @param i18nKey 国际化资源键
     * @param params  资源参数
     */
    private void fail(String i18nKey, Object... params) {
        AssertUtil.isTrue(true).i18n(i18nKey, params).throwIt();
    }
}
