package com.tbs.sql.dialect;

import com.tbs.sql.assembler.ISqlAssembler;

/**
 * SQL 方言提供者 SPI：每个方言实现模块注册一个 Provider，使多套方言实现可在同一容器中共存。
 *
 * <p>Provider 应持有按方言创建的稳定实例，运行期由 {@link SqlDialectRegistry} 按名称索引，
 * 并根据实体元数据解析出的数据源标识选择对应方言与组装器。</p>
 *
 * @author abstergo
 * @since 3.0.0
 * @see SqlDialectRegistry
 * @see SqlDialectResolver
 */
public interface SqlDialectProvider {

    /**
     * 获取方言名称，作为配置值使用。
     *
     * @return 方言名称，例如 mysql、oracle、postgresql、sqlserver
     */
    String dialectName();

    /**
     * 获取方言实例。
     *
     * @return SQL 方言实例
     */
    SqlDialect dialect();

    /**
     * 获取与该方言配套的 SQL 组装器。
     *
     * @return SQL 组装器
     */
    ISqlAssembler assembler();
}
