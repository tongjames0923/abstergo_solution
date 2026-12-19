package com.tbs.sql.routing.transaction;

import com.tbs.common.error.AssertUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 事务内数据源一致性保护：记录事务首次物化连接使用的数据源标识，阻止同一事务切换到其它数据源。
 *
 * <p>首次通过路由数据源获取物理连接时，如果当前存在 Spring 事务，则把源标识绑定到
 * {@link TransactionSynchronizationManager} 的专用资源键，并在事务完成后清理。
 * Mapper 路由包装器在每次调用前检查本事务已绑定的源标识，不一致时快速失败，
 * 避免同一事务内后续 SQL 被静默执行在已绑定的其它数据源连接上。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
public class RoutingTransactionSourceGuard {

    /**
     * 日志记录器
     */
    private static final Logger log = LoggerFactory.getLogger(RoutingTransactionSourceGuard.class);

    /**
     * 事务内数据源标识资源键
     */
    private static final Object TRANSACTION_SOURCE_KEY = new Object();

    /**
     * Mapper 调用前校验请求数据源与当前事务已绑定数据源是否一致。
     *
     * @param sourceId 本次 Mapper 解析出的数据源标识，空白/保留标识表示默认源
     */
    public void checkMapperSource(String sourceId) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        String requested = normalizeKey(sourceId);
        Object bound = TransactionSynchronizationManager.getResource(TRANSACTION_SOURCE_KEY);
        if (bound != null && !bound.equals(requested)) {
            log.debug("事务内数据源校验失败：boundSourceId={}, requestedSourceId={}", bound, requested);
            fail("sql.routing.transaction.source-mismatch", bound, requested);
        }
    }

    /**
     * 路由数据源完成物理连接获取后记录本次事务绑定的数据源标识。
     *
     * @param routeKey 本次路由选择使用的源标识
     */
    public void recordConnectionSource(String routeKey) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            return;
        }
        String sourceId = normalizeKey(routeKey);
        Object bound = TransactionSynchronizationManager.getResource(TRANSACTION_SOURCE_KEY);
        if (bound != null) {
            if (!bound.equals(sourceId)) {
                log.debug("事务已绑定其它数据源：boundSourceId={}, currentSourceId={}", bound, sourceId);
                fail("sql.routing.transaction.source-mismatch", bound, sourceId);
            }
            return;
        }
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            log.debug("事务同步未激活，跳过数据源绑定：sourceId={}", sourceId);
            return;
        }
        TransactionSynchronizationManager.bindResource(TRANSACTION_SOURCE_KEY, sourceId);
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                try {
                    if (TransactionSynchronizationManager.hasResource(TRANSACTION_SOURCE_KEY)) {
                        TransactionSynchronizationManager.unbindResource(TRANSACTION_SOURCE_KEY);
                    }
                } catch (IllegalStateException e) {
                    log.debug("清理事务数据源绑定资源失败：{}", e.getMessage());
                }
            }
        });
        log.debug("事务绑定路由数据源：sourceId={}", sourceId);
    }

    /**
     * 归一化源标识，空白返回默认源标识。
     *
     * @param sourceId 原始源标识
     * @return 归一化后的源标识
     */
    public static String normalizeKey(String sourceId) {
        if (sourceId == null) {
            return TransactionDefaults.DEFAULT_SOURCE_KEY;
        }
        String trimmed = sourceId.trim();
        return trimmed.isEmpty() ? TransactionDefaults.DEFAULT_SOURCE_KEY : trimmed;
    }

    /**
     * 默认源标识常量持有，避免与路由数据源类循环依赖。
     */
    private static final class TransactionDefaults {

        /**
         * 默认源标识
         */
        private static final String DEFAULT_SOURCE_KEY = "default";

        private TransactionDefaults() {
        }
    }

    /**
     * 抛出国际化断言异常。
     *
     * @param i18nKey 国际化资源键
     * @param params  资源参数
     */
    private static void fail(String i18nKey, Object... params) {
        AssertUtil.isTrue(true).i18n(i18nKey, params).throwIt();
    }
}
