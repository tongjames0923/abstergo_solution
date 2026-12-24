package com.tbs.app.service;

import com.tbs.cache.ICacheListenner;
import com.tbs.common.data.IDataHolder;
import com.tbs.common.data.IDataHolderManager;
import com.tbs.common.data.ValueWrapper;
import com.tbs.lock.util.LockUtil;
import com.tbs.web.exception.NotFoundTokenException;
import org.springframework.cache.Cache;
import org.springframework.stereotype.Service;

import java.util.*;
import java.util.stream.Collectors;

/**
 * @author abstergo
 */
@Service
public class CacheListenner implements ICacheListenner {

    private static final String HOLDER_NAME = "CACHE_INFO_HOLDER";
    private IDataHolder holder;

    public CacheListenner(IDataHolderManager holderManager) {
        holder = holderManager.getDataHolder(HOLDER_NAME)
            .orElseThrow(() -> new NotFoundTokenException("未获取有效的数据容器记录"));
    }

    @Override
    public boolean support(Cache cache) {
        return true;
    }

    @Override
    public void onGet(String cacheName, Object key, Object value) {
    }

    @Override
    public void onPut(String cacheName, Object key, Object value) {
        LockUtil.getInstance().lockThen(this, () -> {
            var map = holder.computeIfAbsent(HOLDER_NAME, (f) -> {
                return new HashMap();
            });
            var temp = map.computeIfAbsent(cacheName, (s) -> new HashSet<>());
            if (temp == null) {
                return;
            }
            var set = toKeySet(temp);
            set.add(key);
            map.put(cacheName, set);
            holder.set(HOLDER_NAME, map, true);

        });
    }

    @Override
    public void onEvict(String cacheName, Object key) {
        LockUtil.getInstance().lockThen(this, () -> {
            var map = holder.computeIfAbsent(HOLDER_NAME, (f) -> {
                return new HashMap();
            });
            var temp = map.computeIfAbsent(cacheName, (s) -> new HashSet<>());
            if (temp == null) {
                return;
            }
            var set = toKeySet(temp);
            set.remove(key);
            map.put(cacheName, set);
            holder.set(HOLDER_NAME, map, true);

        });
    }

    /**
     * 将数据持有者中存储的缓存键集合还原为可变 Set
     * <p>
     * 数据持有者基于 Redis JSON 序列化时，集合反序列化后为 ArrayList 而非 HashSet，
     * 直接强制转换为 Set 会抛出 ClassCastException，此处统一转换为可变 Set 后使用。
     * </p>
     *
     * @param value 数据持有者中取出的原始值
     * @return 可变键集合，非集合或空值时返回空集合
     */
    @SuppressWarnings("unchecked")
    private static Set<Object> toKeySet(Object value) {
        if (value instanceof Set<?> set) {
            return (Set<Object>)set;
        }
        if (value instanceof Collection<?> collection) {
            return new LinkedHashSet<>(collection);
        }
        return new LinkedHashSet<>();
    }

    @Override
    public void onClear(String cacheName) {
        LockUtil.getInstance().lockThen(this, () -> {
            var map = holder.computeIfAbsent(HOLDER_NAME, (f) -> {
                return new HashMap();
            });
            map.remove(cacheName);
            holder.set(HOLDER_NAME, map, true);
        });
    }

    /**
     * 清空缓存键登记
     * <p>
     * 全局清空缓存时直接清空登记表，避免历史上登记的缓存名称与键残留；
     * 各节点后续逐缓存派发的 {@code onClear} 会再次移除已不存在的名称，幂等无副作用。
     * </p>
     */
    public void clearAll() {
        LockUtil.getInstance().lockThen(this, () -> {
            holder.set(HOLDER_NAME, new HashMap<>(), true);
        });
    }

    public List<Object> getKeys(String cacheName) {
        ValueWrapper<List<Object>> valueWrapper = ValueWrapper.empty();
        LockUtil.getInstance().lockThen(this, () -> {
            var map = holder.computeIfAbsent(HOLDER_NAME, (f) -> {
                return new HashMap();
            });
            Set set = toKeySet(map.getOrDefault(cacheName, new HashSet<>()));
            List list = (List)set.stream().collect(Collectors.toList());
            valueWrapper.set(list);
        });
        return valueWrapper.get().orElse(List.of());
    }

    public List<String> getCacheNames() {
        ValueWrapper<List<String>> valueWrapper = ValueWrapper.empty();
        LockUtil.getInstance().lockThen(this, () -> {
            var map = holder.computeIfAbsent(HOLDER_NAME, (f) -> {
                return new HashMap();
            });
            var l = (List)map.keySet().stream().map((m) -> {
                return m.toString();
            }).collect(Collectors.toList());
            valueWrapper.set(l);
        });
        return valueWrapper.get().orElse(List.of());
    }

    /**
     * 缓存过期事件回调
     * <p>
     * 当缓存项过期时触发此方法
     * </p>
     *
     * @param cacheName 缓存名称
     * @param key       缓存键
     */
    @Override
    public void calledExpire(String cacheName, Object key, Date expireTime) {

    }
}
