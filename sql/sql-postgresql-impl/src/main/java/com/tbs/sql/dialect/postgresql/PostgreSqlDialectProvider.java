package com.tbs.sql.dialect.postgresql;

import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.assembler.impl.DefaultSqlAssembler;
import com.tbs.sql.dialect.SqlDialect;
import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.extractor.CommonGroupExtractor;
import com.tbs.sql.dialect.extractor.CommonOrderExtractor;
import com.tbs.sql.dialect.extractor.CommonWhereExtractor;
import com.tbs.sql.dialect.postgresql.extractor.PostgreSqlLimitExtractor;
import com.tbs.sql.dialect.postgresql.extractor.PostgreSqlSelectExtractor;

/**
 * PostgreSQL 方言提供者：持有 PostgreSQL 方言与配套组装器的稳定实例。
 *
 * @author abstergo
 * @since 3.0.0
 * @see PostgreSqlDialect
 */
public class PostgreSqlDialectProvider implements SqlDialectProvider {

    /**
     * 方言名称
     */
    public static final String DIALECT_NAME = "postgresql";

    /**
     * PostgreSQL 方言实例
     */
    private final SqlDialect dialect;

    /**
     * SQL 组装器
     */
    private final ISqlAssembler assembler;

    /**
     * 构造 PostgreSQL 方言提供者。
     */
    public PostgreSqlDialectProvider() {
        this.dialect = new PostgreSqlDialect(new CommonGroupExtractor(), new CommonOrderExtractor(),
            new PostgreSqlLimitExtractor(), new PostgreSqlSelectExtractor(), new CommonWhereExtractor("PostgreSQL"));
        this.assembler = new DefaultSqlAssembler();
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
