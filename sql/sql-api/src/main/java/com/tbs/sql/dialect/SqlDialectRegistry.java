package com.tbs.sql.dialect;

import com.tbs.common.error.AssertUtil;
import com.tbs.sql.assembler.ISqlAssembler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.stream.Collectors;

/**
 * 方言注册表：收集容器中全部 {@link SqlDialectProvider} 并按方言名称索引。
 *
 * <p>使多套方言实现可以在同一应用中共存，供 {@link SqlDialectResolver}
 * 按实体解析出的数据源标识选择对应方言与组装器。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlDialectProvider
 * @see SqlDialectResolver
 */
public final class SqlDialectRegistry {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(SqlDialectRegistry.class);

    /**
     * 方言名称到解析结果的映射，保持注册顺序
     */
    private final Map<String, ResolvedSqlDialect> dialects;

    /**
     * 根据方言提供者集合构建注册表。
     *
     * @param providers 方言提供者集合，可为 null 或空集合
     */
    public SqlDialectRegistry(Collection<SqlDialectProvider> providers) {
        Map<String, ResolvedSqlDialect> registered = new LinkedHashMap<>();
        if (providers != null) {
            for (SqlDialectProvider provider : providers) {
                register(registered, provider);
            }
        }
        this.dialects = Collections.unmodifiableMap(registered);
        log.debug("SQL方言注册完成：dialectCount={}, dialects={}", dialects.size(), dialects.keySet());
    }

    /**
     * 获取指定名称的方言解析结果；不存在时中断执行。
     *
     * @param dialectName 方言名称，不能为空
     * @return 方言解析结果
     */
    public ResolvedSqlDialect require(String dialectName) {
        String normalized = normalizeName(dialectName);
        ResolvedSqlDialect resolved = dialects.get(normalized);
        if (resolved == null) {
            fail("sql.dialect.not-found", dialectName == null ? "" : dialectName);
        }
        return resolved;
    }

    /**
     * 按名称查找方言解析结果。
     *
     * @param dialectName 方言名称
     * @return 方言解析结果，不存在或名称为空时返回 null
     */
    public ResolvedSqlDialect find(String dialectName) {
        String normalized = normalizeName(dialectName);
        return normalized.isEmpty() ? null : dialects.get(normalized);
    }

    /**
     * 获取已注册方言数量。
     *
     * @return 方言数量
     */
    public int size() {
        return dialects.size();
    }

    /**
     * 获取全部已注册方言。
     *
     * @return 不可修改的方言结果集合
     */
    public Collection<ResolvedSqlDialect> all() {
        return dialects.values();
    }

    /**
     * 仅存在一个方言实现时返回该实现。
     *
     * @return 唯一方言解析结果；不存在或存在多个时返回 null
     */
    public ResolvedSqlDialect singleOrNull() {
        return dialects.size() == 1 ? dialects.values().iterator().next() : null;
    }

    /**
     * 获取全部已注册方言名称，用于错误提示。
     *
     * @return 逗号分隔的方言名称列表
     */
    public String dialectNames() {
        return dialects.keySet().stream().collect(Collectors.joining(","));
    }

    /**
     * 注册单个方言提供者。
     *
     * @param registered 目标映射
     * @param provider   方言提供者
     */
    private static void register(Map<String, ResolvedSqlDialect> registered, SqlDialectProvider provider) {
        if (provider == null) {
            fail("sql.dialect.provider.empty");
        }
        String name = normalizeName(provider.dialectName());
        if (name.isEmpty()) {
            fail("sql.dialect.provider.name.empty");
        }
        if (registered.containsKey(name)) {
            fail("sql.dialect.duplicate", name);
        }
        SqlDialect dialect = provider.dialect();
        if (dialect == null) {
            fail("sql.dialect.instance.missing", name);
        }
        ISqlAssembler assembler = provider.assembler();
        if (assembler == null) {
            fail("sql.dialect.assembler.missing", name);
        }
        log.debug("注册SQL方言：dialect={}, dialectClass={}, assemblerClass={}",
            name, dialect.getClass().getName(), assembler.getClass().getName());
        registered.put(name, new ResolvedSqlDialect(name, dialect, assembler));
    }

    /**
     * 归一化方言名称：去首尾空白并转小写。
     *
     * @param dialectName 原始方言名称
     * @return 归一化名称，空值返回空串
     */
    private static String normalizeName(String dialectName) {
        return dialectName == null ? "" : dialectName.trim().toLowerCase(Locale.ROOT);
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
