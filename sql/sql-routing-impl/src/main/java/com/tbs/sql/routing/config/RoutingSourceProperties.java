package com.tbs.sql.routing.config;

import lombok.Data;

/**
 * 单个副数据源配置属性。
 *
 * <p>连接池由路由功能包内部根据这些属性创建并由注册表统一关闭，不注册为 Spring DataSource Bean，
 * 避免导致 Spring Boot 默认数据源自动配置退避。副库表结构由迁移脚本维护。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
@Data
public class RoutingSourceProperties {

    /**
     * JDBC 连接地址
     */
    private String url;

    /**
     * 数据库用户名
     */
    private String username;

    /**
     * 数据库密码
     */
    private String password;

    /**
     * JDBC 驱动类名，可留空由驱动推断
     */
    private String driverClassName;

    /**
     * 该数据源使用的方言名称，可留空回退默认方言
     */
    private String dialect;

    /**
     * 连接池参数
     */
    private RoutingHikariProperties hikari = new RoutingHikariProperties();
}
