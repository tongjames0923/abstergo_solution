package com.tbs.sql.dialect.mysql;

import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.assembler.impl.DefaultSqlAssembler;
import com.tbs.sql.dialect.SqlDialect;
import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.extractor.CommonGroupExtractor;
import com.tbs.sql.dialect.extractor.CommonOrderExtractor;
import com.tbs.sql.dialect.extractor.CommonSelectExtractor;
import com.tbs.sql.dialect.extractor.CommonWhereExtractor;
import com.tbs.sql.dialect.mysql.extractor.MysqlLimitExtractor;

/**
 * MySQL 方言提供者：持有 MySQL 方言与配套组装器的稳定实例。
 *
 * @author abstergo
 * @since 3.0.0
 * @see MysqlDialect
 */
public class MysqlDialectProvider implements SqlDialectProvider {

    /**
     * 方言名称
     */
    public static final String DIALECT_NAME = "mysql";

    /**
     * MySQL 方言实例
     */
    private final SqlDialect dialect;

    /**
     * SQL 组装器
     */
    private final ISqlAssembler assembler;

    /**
     * 构造 MySQL 方言提供者。
     */
    public MysqlDialectProvider() {
        this.dialect = new MysqlDialect(new CommonGroupExtractor(), new CommonOrderExtractor(),
            new MysqlLimitExtractor(), new CommonSelectExtractor(), new CommonWhereExtractor("MySQL"));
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
