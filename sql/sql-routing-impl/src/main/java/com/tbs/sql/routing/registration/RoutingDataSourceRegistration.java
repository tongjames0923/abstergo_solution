package com.tbs.sql.routing.registration;

import javax.sql.DataSource;
import java.util.function.Supplier;

/**
 * 副数据源注册描述 Bean。
 *
 * <p>本类不是 {@link DataSource}，不会触发 Spring Boot 默认数据源自动配置退避；
 * 路由功能包收集该类型的 Bean 后统一通过 {@link Supplier} 创建并管理副库连接池。</p>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * @Bean
 * RoutingDataSourceRegistration reportSource() {
 *     return RoutingDataSourceRegistration.builder("report")
 *         .dialect("mysql")
 *         .dataSource(() -> buildReportHikari())
 *         .build();
 * }
 * }</pre>
 *
 * @author abstergo
 * @since 3.0.0
 */
public final class RoutingDataSourceRegistration {

    /**
     * 数据源标识
     */
    private final String sourceId;

    /**
     * 方言名称，可为空回退默认方言
     */
    private final String dialectName;

    /**
     * 数据源供应器
     */
    private final Supplier<DataSource> dataSourceSupplier;

    /**
     * 构造注册描述。
     *
     * @param builder 构建器
     */
    private RoutingDataSourceRegistration(Builder builder) {
        this.sourceId = builder.sourceId;
        this.dialectName = builder.dialectName;
        this.dataSourceSupplier = builder.dataSourceSupplier;
    }

    /**
     * 创建指定数据源标识的构建器。
     *
     * @param sourceId 数据源标识，不能为空白，不能为保留值 default
     * @return 构建器
     */
    public static Builder builder(String sourceId) {
        return new Builder(sourceId);
    }

    /**
     * 获取数据源标识。
     *
     * @return 数据源标识
     */
    public String getSourceId() {
        return sourceId;
    }

    /**
     * 获取方言名称。
     *
     * @return 方言名称，可为 null
     */
    public String getDialectName() {
        return dialectName;
    }

    /**
     * 获取数据源供应器。
     *
     * @return 数据源供应器，可为 null（由注册表校验）
     */
    public Supplier<DataSource> getDataSourceSupplier() {
        return dataSourceSupplier;
    }

    /**
     * 副数据源注册描述构建器。
     *
     * @author abstergo
     * @since 3.0.0
     */
    public static final class Builder {

        /**
         * 数据源标识
         */
        private final String sourceId;

        /**
         * 方言名称
         */
        private String dialectName;

        /**
         * 数据源供应器
         */
        private Supplier<DataSource> dataSourceSupplier;

        /**
         * 构造构建器。
         *
         * @param sourceId 数据源标识
         */
        private Builder(String sourceId) {
            this.sourceId = sourceId;
        }

        /**
         * 设置方言名称。
         *
         * @param dialectName 方言名称
         * @return 当前构建器
         */
        public Builder dialect(String dialectName) {
            this.dialectName = dialectName;
            return this;
        }

        /**
         * 设置数据源供应器。
         *
         * @param dataSourceSupplier 数据源供应器
         * @return 当前构建器
         */
        public Builder dataSource(Supplier<DataSource> dataSourceSupplier) {
            this.dataSourceSupplier = dataSourceSupplier;
            return this;
        }

        /**
         * 直接使用已有 DataSource 实例作为供应器（实例生命周期由路由注册表管理）。
         *
         * @param dataSource 数据源实例
         * @return 当前构建器
         */
        public Builder dataSource(DataSource dataSource) {
            this.dataSourceSupplier = () -> dataSource;
            return this;
        }

        /**
         * 构建副数据源注册描述。
         *
         * @return 注册描述
         */
        public RoutingDataSourceRegistration build() {
            return new RoutingDataSourceRegistration(this);
        }
    }
}
