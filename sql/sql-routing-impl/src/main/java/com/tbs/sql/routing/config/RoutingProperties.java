package com.tbs.sql.routing.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 多数据源路由配置属性，前缀 {@code tbs.sql.routing}。
 *
 * <h3>配置项</h3>
 * <ul>
 *   <li>{@code enable}：路由功能总开关，默认 false</li>
 *   <li>{@code default-dialect}：默认数据源方言名，覆盖基座 {@code tbs.sql.default-dialect}</li>
 *   <li>{@code sources}：副数据源配置映射，键为数据源标识（不能为保留值 {@code default}）</li>
 * </ul>
 *
 * @author abstergo
 * @since 3.0.0
 * @see RoutingSourceProperties
 */
@Data
@ConfigurationProperties("tbs.sql.routing")
public class RoutingProperties {

    /**
     * 是否启用多数据源路由功能，默认 false
     */
    private boolean enable = false;

    /**
     * 默认数据源使用的方言名称；为空时回退 {@code tbs.sql.default-dialect}
     */
    private String defaultDialect;

    /**
     * 副数据源配置映射，键为数据源标识
     */
    private Map<String, RoutingSourceProperties> sources = new LinkedHashMap<>();
}
