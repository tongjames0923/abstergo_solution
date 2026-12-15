package com.tbs.sql.routing.i18n;

import com.tbs.common.i18n.AbstractMessageSourceProvider;

/**
 * SQL 路由模块消息源提供者。
 *
 * <p>注册 basename {@code messages-sql-routing}，对应 classpath 下
 * {@code messages-sql-routing.properties} 与 {@code messages-sql-routing_en_US.properties}，
 * 供路由配置校验、副源注册、事务跨源保护与 jkit 同步错误文案解析。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
public class SqlRoutingMessageSourceProvider extends AbstractMessageSourceProvider {

    /**
     * 获取消息资源 basename。
     *
     * @return 消息资源 basename
     */
    @Override
    public String getBasename() {
        return "messages-sql-routing";
    }

    /**
     * 获取消息源优先级，与 SQL 模块消息源错开。
     *
     * @return 优先级值
     */
    @Override
    public int getOrder() {
        return -490;
    }
}
