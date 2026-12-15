package com.tbs.sql.mapper;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.i18n.I18nUtil;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Mapper 接口与实体类型的绑定注册表。
 *
 * <p>{@link com.tbs.sql.annotation.core.SqlEntityScan} 在启动期扫描到实体后，把所有
 * {@link IFrameworkMapper} Bean 的实体泛型解析出来写入这里，并提示未纳入扫描范围的实体
 * （未纳入不算错误，运行期仍可按需加载元数据，只是不参与启动期预热）。只有无法解析
 * 实体泛型的 Mapper 才在启动期报错。运行期 {@link IFrameworkMapper#query()} 直接按 Mapper 接口
 * 查表得到实体类型，避免每次调用都反射遍历接口继承链。</p>
 *
 * <p>未启用 {@code @SqlEntityScan} 或扫描范围为空时不做校验；{@link #getOrResolve(Class)}
 * 对未绑定的 Mapper 仍可按泛型惰性解析并缓存，保持原有无注解场景的行为。</p>
 *
 * @author abstergo
 * @since 3.0.0
 */
public final class MapperEntityBindingRegistry {

    private static final Logger log = LoggerFactory.getLogger(MapperEntityBindingRegistry.class);
    private static final Map<Class<?>, Class<?>> BINDINGS = new ConcurrentHashMap<>(64);
    private static volatile Set<Class<?>> scannedEntities = Set.of();
    private static volatile boolean validationEnabled;

    private MapperEntityBindingRegistry() {
    }

    /**
     * 批量绑定 Mapper 接口与实体类型。
     *
     * <p>未纳入 {@code @SqlEntityScan} 扫描范围的实体只输出告警并照常完成绑定，不中断启动；
     * 运行期访问该实体时仍可惰性加载元数据。只有无法解析实体泛型的 Mapper 才视为错误。</p>
     *
     * @param mapperTypes 容器内的 Mapper 接口类型
     * @param scanned     {@code @SqlEntityScan} 已扫描并校验通过的实体集合
     * @param validate    是否对未纳入扫描范围的实体输出告警
     * @throws IllegalStateException 存在无法解析实体泛型的 Mapper 时抛出，汇总列出全部问题
     */
    public static void bindAll(Collection<Class<?>> mapperTypes, Set<Class<?>> scanned, boolean validate) {
        BINDINGS.clear();
        scannedEntities = scanned == null || scanned.isEmpty() ? Set.of() : Set.copyOf(scanned);
        validationEnabled = validate && !scannedEntities.isEmpty();
        if (mapperTypes == null || mapperTypes.isEmpty()) {
            return;
        }

        Map<Class<?>, String> problems = new LinkedHashMap<>();
        List<String> unscanned = new ArrayList<>();
        for (Class<?> mapperType : mapperTypes) {
            if (mapperType == null || !IFrameworkMapper.class.isAssignableFrom(mapperType)) {
                continue;
            }
            Class<?> entityClass = MapperEntityTypeResolver.resolveEntityClass(mapperType);
            if (entityClass == null) {
                problems.put(mapperType, "无法解析Mapper接口声明的实体泛型，请确认其继承IFrameworkMapper/GenericMapper并声明实体类型");
                continue;
            }
            if (validationEnabled && !scannedEntities.contains(entityClass)) {
                unscanned.add(mapperType.getName() + " -> " + entityClass.getName());
            }
            BINDINGS.put(mapperType, entityClass);
        }

        if (!problems.isEmpty()) {
            problems.keySet().forEach(BINDINGS::remove);
            StringBuilder detail = new StringBuilder();
            problems.forEach((mapperType, reason) ->
                detail.append("\n  - ").append(mapperType.getName()).append("：").append(reason));
            AssertUtil.throwError(() -> new IllegalStateException(
                I18nUtil.get("sql.mapper.entity.binding.validation.failed", problems.size(), detail.toString())));
        }
        if (!unscanned.isEmpty()) {
            log.warn("@SqlEntityScan 有 {} 个 Mapper 的实体未纳入扫描范围，已跳过启动期预热，运行期将按需加载：{}",
                unscanned.size(), unscanned);
        }
        log.info("@SqlEntityScan 已完成 {} 个 Mapper 与实体的绑定，未纳入扫描范围 {} 个",
            BINDINGS.size(), unscanned.size());
    }

    /**
     * 取 Mapper 接口对应的实体类型；未绑定时按泛型惰性解析并缓存。
     *
     * @param mapperType Mapper 接口类型
     * @return 实体类型
     * @throws IllegalStateException Mapper 类型为空或无法解析实体泛型时抛出
     */
    public static Class<?> getOrResolve(Class<?> mapperType) {
        if (mapperType == null) {
            AssertUtil.throwError(() ->
                new IllegalStateException(I18nUtil.get("sql.mapper.type.unresolved")));
        }
        Class<?> bound = BINDINGS.get(mapperType);
        if (bound != null) {
            return bound;
        }
        Class<?> resolved = MapperEntityTypeResolver.resolveEntityClass(mapperType);
        if (resolved == null) {
            AssertUtil.throwError(() -> new IllegalStateException(
                I18nUtil.get("sql.mapper.entity.type.unresolved", mapperType.getName())));
        }
        Class<?> raced = BINDINGS.putIfAbsent(mapperType, resolved);
        return raced != null ? raced : resolved;
    }

    /**
     * 已扫描并被绑定的实体集合，仅供诊断使用。
     *
     * @return 实体类型集合的不可变快照
     */
    public static Set<Class<?>> scannedEntities() {
        return scannedEntities;
    }

    /**
     * 清空注册表，仅供单元测试隔离使用。
     */
    static void clear() {
        BINDINGS.clear();
        scannedEntities = Set.of();
        validationEnabled = false;
    }
}
