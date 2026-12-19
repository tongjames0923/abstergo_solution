package com.tbs.sql.dialect.oracle;

import com.tbs.sql.assembler.ISqlAssembler;
import com.tbs.sql.dialect.SqlDialect;
import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.extractor.CommonGroupExtractor;
import com.tbs.sql.dialect.extractor.CommonOrderExtractor;
import com.tbs.sql.dialect.extractor.CommonSelectExtractor;
import com.tbs.sql.dialect.extractor.CommonWhereExtractor;
import com.tbs.sql.dialect.oracle.extractor.OracleLimitExtractor;

/**
 * Oracle 方言提供者：持有 Oracle 方言与配套组装器的稳定实例。
 *
 * @author abstergo
 * @since 3.0.0
 * @see OracleDialect
 */
public class OracleDialectProvider implements SqlDialectProvider {

    /**
     * 方言名称
     */
    public static final String DIALECT_NAME = "oracle";

    /**
     * Oracle 方言实例
     */
    private final SqlDialect dialect;

    /**
     * SQL 组装器
     */
    private final ISqlAssembler assembler;

    /**
     * 构造 Oracle 方言提供者。
     */
    public OracleDialectProvider() {
        this.dialect = new OracleDialect(new CommonGroupExtractor(), new CommonOrderExtractor(),
            new OracleLimitExtractor(), new CommonSelectExtractor(), new CommonWhereExtractor("Oracle"));
        this.assembler = new OracleAssembler();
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
