package com.tbs.app.service;

import com.tbs.cache.integration.AbstractTtlAdaptCacheMananger;
import com.tbs.cache.invalidation.CacheEventUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 缓存管理服务
 * <p>
 * 提供缓存的全局管理能力，清空操作经缓存事件广播到全部节点执行。
 * </p>
 *
 * @author abstergo
 * @since 2.0.0
 */
@Service
public class CacheManageService {

    /**
     * 缓存管理器
     */
    @Resource
    private AbstractTtlAdaptCacheMananger cacheManager;

    /**
     * 缓存键收集监听器
     */
    @Resource
    private CacheListenner cacheListenner;

    /**
     * 清空全部节点上的全部缓存
     * <p>
     * 待清空名称取管理端登记名称与本节点已知缓存名称的并集，发布全局清空事件后由各节点（含本节点）执行清空；
     * 同时清空管理端缓存键登记，保证页面刷新后列表为空。事件发布器不可用时退化为仅清空本节点缓存。
     * </p>
     */
    public void clearAll() {
        Set<String> cacheNames = new LinkedHashSet<>(cacheListenner.getCacheNames());
        cacheNames.addAll(cacheManager.getCacheNames());
        int published = CacheEventUtils.publishClearAllEvent(cacheNames);
        cacheListenner.clearAll();
        if (published > 0) {
            return;
        }
        for (String cacheName : cacheNames) {
            var cache = cacheManager.getCache(cacheName);
            if (cache != null) {
                cache.clear();
            }
        }
    }
}
