package com.tbs.sql.dialect.sqlserver;

import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.dialect.SqlDialect;
import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.extractor.CommonGroupExtractor;
import com.tbs.sql.dialect.extractor.CommonOrderExtractor;
import com.tbs.sql.dialect.extractor.CommonSelectExtractor;
import com.tbs.sql.dialect.extractor.CommonWhereExtractor;
import com.tbs.sql.dialect.sqlserver.extractor.SqlServerLimitExtractor;

/**
 * SQL Server 方言提供者：持有 SQL Server 方言与配套组装器的稳定实例。
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlServerDialect
 */
public class SqlServerDialectProvider implements SqlDialectProvider {

    /**
     * 方言名称
     */
    public static final String DIALECT_NAME = "sqlserver";

    /**
     * SQL Server 方言实例
     */
    private final SqlDialect dialect;

    /**
     * SQL 组装器
     */
    private final ISqlAssembler assembler;

    /**
     * 构造 SQL Server 方言提供者。
     */
    public SqlServerDialectProvider() {
        this.dialect = new SqlServerDialect(new CommonGroupExtractor(), new CommonOrderExtractor(),
            new SqlServerLimitExtractor(), new CommonSelectExtractor(), new CommonWhereExtractor("SQL Server"));
        this.assembler = new SqlServerAssembler();
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public String dialectName() {
        return DIALECT_NAME;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public SqlDialect dialect() {
        return dialect;
    }

    /**
     * {@inheritDoc}
     */
    @Override
    public ISqlAssembler assembler() {
        return assembler;
    }
}
