package com.tbs.sql.routing.config;

import lombok.Data;

/**
 * 路由数据源连接池参数配置。
 *
 * <p>字段与 HikariCP 常用配置一一对应，未配置时使用 HikariCP 默认值。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
@Data
public class RoutingHikariProperties {

    /**
     * 连接池名称，未配置时使用 {@code routing-<sourceId>}
     */
    private String poolName;

    /**
     * 最小空闲连接数
     */
    private Integer minimumIdle;

    /**
     * 最大连接数
     */
    private Integer maximumPoolSize;

    /**
     * 获取连接超时时间（毫秒）
     */
    private Long connectionTimeout;

    /**
     * 空闲连接超时时间（毫秒）
     */
    private Long idleTimeout;

    /**
     * 连接最大存活时间（毫秒）
     */
    private Long maxLifetime;

    /**
     * 连接有效性检查语句
     */
    private String connectionTestQuery;
}
