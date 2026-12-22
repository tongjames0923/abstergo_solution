package com.tbs.cache;

import com.tbs.cache.limit.ICacheLimiter;
import com.tbs.cache.limit.ICacheOperationRecorder;
import com.tbs.cache.manual.IManualCacheHandler;
import com.tbs.common.IStartup;
import com.tbs.common.constant.CommonI18nConstant;
import com.tbs.common.data.ValueWrapper;
import com.tbs.common.data.envelope.TypedPayloadUtils;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.function.SSupplier;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.common.util.helper.FeatureWrapperHelper;
import com.tbs.lock.util.LockUtil;
import jakarta.annotation.Resource;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

import static com.tbs.cache.CacheNamesConstants.CACHE_UTILS_SET;

/**
 * 缓存工具类
 * <p>
 * 提供缓存的获取、放入、删除等操作的工具类
 * 实现了单例模式，通过IStartup接口在Spring启动时实例化
 * </p>
 * <p>
 * CACHE_UTILS_SET 存的是泛型擦除后的实体列表，本类使用 common 类型化载荷信封协议
 * （{@link TypedPayloadUtils}）以 JSON 字符串形式存储集合及元素类型信息，读取时还原原类型；
 * 不再使用受限 default typing，不影响全局 ObjectMapper 与 HTTP 契约。
 * 旧格式缓存数据解析失败按缓存未命中处理，由调用方回源重建；无法还原类型的元素按 Map 兜底保留。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Component
public class CacheUtils implements IStartup {
    /**
     * 缓存限制器
     */
    @Resource
    ICacheLimiter limiter;

    /**
     * 缓存操作记录器
     */
    @Resource
    ICacheOperationRecorder recorder;

    /**
     * 手动缓存处理器
     */
    @Resource
    IManualCacheHandler manualCacheHandler;

    /**
     * Spring Cache 管理器
     * <p>
     * CACHE_UTILS_SET 的值由本类自行编解码，需手动读缓存以执行反序列化。
     * </p>
     */
    @Resource
    private CacheManager cacheManager;

    private static CacheUtils instance = null;

    /**
     * Spring启动时的初始化方法
     * <p>
     * 通过SpringUtil获取CacheUtils实例并设置为单例
     * </p>
     *
     * @throws RuntimeException 如果初始化失败
     */
    @Override
    public void startUp() throws RuntimeException {
        instance = SpringUtil.getBean(CacheUtils.class);
    }

    /**
     * 获取CacheUtils单例实例
     * <p>
     * 返回Spring启动时初始化的单例实例
     * </p>
     *
     * @return CacheUtils单例实例
     */
    public static CacheUtils getInstance() {
        return instance;
    }

    /**
     * 获取缓存
     * <p>
     * 根据指定的键和类型从缓存中获取值。
     * 底层 {@link IManualCacheHandler} 采用并发安全存储，读操作为幂等非阻塞，
     * 因此本方法无需加锁，避免同一热点键的读请求被串行化。
     * </p>
     *
     * @param key   缓存键
     * @param clazz 值的类型
     * @param <T>   泛型类型
     * @return 包含缓存值的ValueWrapper对象
     */
    public <T> ValueWrapper<T> get(String key, Class<T> clazz) {
        var val = FeatureWrapperHelper.unwrap(manualCacheHandler.get(key), clazz);
        recorder.onGet(manualCacheHandler, key, val.isPresent() ? 1 : 0);
        limiter.limitExecution(manualCacheHandler, recorder);
        ValueWrapper<T> value = ValueWrapper.empty();
        value.set(val.orElse(null));
        return value;
    }

    /**
     * 放入缓存
     * <p>
     * 将指定的键值对放入缓存中。并发安全存储下单次写入本身原子，无需加锁。
     * </p>
     *
     * @param key   缓存键
     * @param value 缓存值
     * @param <T>   泛型类型
     */
    public <T> void put(String key, T value) {
        if (value == null) {
            return;
        }
        manualCacheHandler.put(key, value);
        recorder.onPut(manualCacheHandler, key, 1);
        limiter.limitExecution(manualCacheHandler, recorder);
    }

    /**
     * 获取缓存，如果缓存中不存在则调用sSupplier获取并放入缓存
     * <p>
     * 命中路径无锁直接返回；仅在真正 miss 时进入加锁 + 双重检查的慢路径，
     * 保证同一 key 只有一个线程执行 sSupplier（防缓存击穿），
     * 同时避免 key 存在但解包失败时抛 {@code NoSuchElementException}（此时回源重建）。
     * </p>
     *
     * @param key       缓存键
     * @param sSupplier 值不存在时的供应函数
     * @param clazz     值的类型
     * @param <T>       泛型类型
     * @return 包含缓存值的ValueWrapper对象
     */
    public <T> ValueWrapper<T> computeIfAbsent(String key, SSupplier<T> sSupplier, Class<T> clazz) {
        // 快路径：无锁读命中，覆盖绝大多数调用
        var cached = FeatureWrapperHelper.unwrap(manualCacheHandler.get(key), clazz);
        if (cached.isPresent()) {
            recorder.onGet(manualCacheHandler, key, 1);
            limiter.limitExecution(manualCacheHandler, recorder);
            return ValueWrapper.of(cached.get());
        }
        // 慢路径：加锁 + 双重检查，仅 miss 时回源，保证 single-flight
        ValueWrapper<T> val = ValueWrapper.empty();
        LockUtil.getInstance().lockThen(key, () -> {
            var recheck = FeatureWrapperHelper.unwrap(manualCacheHandler.get(key), clazz);
            if (recheck.isPresent()) {
                recorder.onGet(manualCacheHandler, key, 1);
                val.set(recheck.get());
            } else {
                var value = sSupplier.get();
                manualCacheHandler.put(key, value);
                recorder.onPut(manualCacheHandler, key, 1);
                val.set(value);
            }
            limiter.limitExecution(manualCacheHandler, recorder);
        });
        return val;
    }

    /**
     * 删除缓存
     * <p>
     * 根据指定的键删除缓存。并发安全存储下单次删除本身原子，无需加锁。
     * </p>
     *
     * @param key 缓存键
     */
    public void remove(String key) {
        manualCacheHandler.remove(key);
        recorder.onRemove(manualCacheHandler, key, 1);
    }

    /**
     * 将指定的值放入缓存中
     * <p>
     * 值以带类型信息的 JSON 字符串存入，读取时由 {@link #cacheableGet(String)} 还原。
     * 使用 ArrayList 包装而非不可变单例列表，避免反序列化时无法构造。
     * </p>
     *
     * @param key   缓存的键
     * @param value 要缓存的对象值
     * @param <T>   值的类型
     * @return 包含该值的单元素列表，value 为 null 时返回空列表
     */
    public <T> List<T> cacheableSet(String key, T value) {
        if (value == null) {
            return CollUtil.emptyList();
        }
        List<T> list = new ArrayList<>(1);
        list.add(value);
        Cache cache = cacheManager.getCache(CACHE_UTILS_SET);
        if (cache != null) {
            String json = TypedPayloadUtils.toJSONString(list);
            AssertUtil.isTrueSystemError(json == null).i18n(CommonI18nConstant.TYPED_PAYLOAD_SERIALIZE_FAILED)
                .throwIt();
            cache.put(key, json);
        }
        return list;
    }

    /**
     * 清除指定键的缓存
     *
     * @param key 要清除的缓存键
     */
    @CacheEvict(cacheNames = CACHE_UTILS_SET, key = "#key")
    public void cacheableEvict(String key) {
    }

    /**
     * 清除所有缓存条目
     */
    @CacheEvict(cacheNames = CACHE_UTILS_SET, allEntries = true)
    public void cacheableEvictAll() {
    }

    /**
     * 根据键从缓存中获取值
     * <p>
     * 手动读缓存而非使用 {@code @Cacheable}：注解在命中时不会执行方法体，无法完成反序列化。
     * 读到的非字符串旧数据视为未命中返回 null，由调用方回源重建。
     * </p>
     *
     * @param key 缓存的键
     * @param <T> 值的类型
     * @return 缓存中存储的值列表，如果未找到则返回null
     */
    @SuppressWarnings("unchecked")
    public <T> List<T> cacheableGet(String key) {
        Cache cache = cacheManager.getCache(CACHE_UTILS_SET);
        if (cache == null) {
            return null;
        }
        Cache.ValueWrapper wrapper = cache.get(key);
        Object raw = wrapper == null ? null : wrapper.get();
        if (!(raw instanceof String json)) {
            return null;
        }
        return (List<T>)TypedPayloadUtils.parseListOrMap(json, null);
    }

}
