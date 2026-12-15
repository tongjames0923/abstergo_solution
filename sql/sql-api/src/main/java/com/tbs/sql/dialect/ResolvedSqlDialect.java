package com.tbs.sql.dialect;

import com.tbs.sql.assembler.ISqlAssembler;

/**
 * 方言解析结果：方言名称、方言实例与配套 SQL 组装器。
 *
 * <p>由 {@link SqlDialectResolver} 根据数据源标识从 {@link SqlDialectRegistry} 中解析得到，
 * 供查询引擎、通用 Mapper Provider 与标识符工具在生成 SQL 时使用。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlDialectRegistry
 * @see SqlDialectResolver
 */
public final class ResolvedSqlDialect {

    /**
     * 方言名称
     */
    private final String dialectName;

    /**
     * SQL 方言实例
     */
    private final SqlDialect dialect;

    /**
     * SQL 组装器
     */
    private final ISqlAssembler assembler;

    /**
     * 构造方言解析结果。
     *
     * @param dialectName 方言名称
     * @param dialect     SQL 方言实例
     * @param assembler   SQL 组装器
     */
    public ResolvedSqlDialect(String dialectName, SqlDialect dialect, ISqlAssembler assembler) {
        this.dialectName = dialectName;
        this.dialect = dialect;
        this.assembler = assembler;
    }

    /**
     * 获取方言名称。
     *
     * @return 方言名称
     */
    public String getDialectName() {
        return dialectName;
    }

    /**
     * 获取 SQL 方言实例。
     *
     * @return SQL 方言实例
     */
    public SqlDialect getDialect() {
        return dialect;
    }

    /**
     * 获取 SQL 组装器。
     *
     * @return SQL 组装器
     */
    public ISqlAssembler getAssembler() {
        return assembler;
    }
}
