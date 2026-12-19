package com.tbs.sql.autoconfig;

import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.postgresql.PostgreSqlDialectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * PostgreSQL 方言自动配置类，注册 PostgreSQL 方言提供者。
 *
 * <p>注册单个 {@link SqlDialectProvider}，使 PostgreSQL 方言与其他方言实现可在同一容器中共存；
 * 方言实例、提取器与组装器由 {@link PostgreSqlDialectProvider} 统一持有。</p>
 *
 * @author abstergo
 * @since 2.0.0
 * @see PostgreSqlDialectProvider
 */
@AutoConfiguration
public class PostgreSqlDialectAutoConfiguration {

    /**
     * 注册 PostgreSQL 方言提供者。
     *
     * @return PostgreSQL 方言提供者
     */
    @Bean
    public SqlDialectProvider postgreSqlDialectProvider() {
        return new PostgreSqlDialectProvider();
    }
}
