package com.tbs.sql.autoconfig;

import com.tbs.sql.dialect.SqlDialectProvider;
import com.tbs.sql.dialect.mysql.MysqlDialectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.context.annotation.Bean;

/**
 * MySQL 方言自动配置类，注册 MySQL 方言提供者。
 *
 * <p>注册单个 {@link SqlDialectProvider}，使 MySQL 方言与其他方言实现可在同一容器中共存；
 * 方言实例、提取器与组装器由 {@link MysqlDialectProvider} 统一持有。</p>
 *
 * <h3>主要功能</h3>
 * <ul>
 *   <li>注册MySQL方言提供者 {@link MysqlDialectProvider}</li>
 *   <li>由方言注册表按数据源配置选择并解析方言与组装器</li>
 * </ul>
 *
 * @author abstergo
 * @since 2.0.0
 * @see MysqlDialectProvider
 */
@AutoConfiguration
public class MysqlDialectAutoConfiguration {

    /**
     * 注册 MySQL 方言提供者。
     *
     * @return MySQL 方言提供者
     */
    @Bean
    public SqlDialectProvider mysqlDialectProvider() {
        return new MysqlDialectProvider();
    }
}
