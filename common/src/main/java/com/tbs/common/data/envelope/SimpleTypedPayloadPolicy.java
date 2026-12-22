package com.tbs.common.data.envelope;

import com.tbs.common.util.base.StrUtil;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 类型化载荷信封默认策略
 * <p>
 * 默认规则：所有非 final 的具体/抽象/接口类型均自动套用信封；基本类型、数组、枚举、
 * 注解类型以及标注 {@link NoTypedPayload} 或命中排除清单的类型不套信封。
 * 另支持强制信封白名单，用于全局 Jackson 定制会改变 JSON 值形态的基础类型：
 * 默认包含 {@code java.lang.Long}/{@code long}（全局 Long→String，无目标类型读取会失真），
 * 可继续通过配置追加；强制白名单同样受排除清单约束。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class SimpleTypedPayloadPolicy implements ITypedPayloadPolicy {

    /**
     * 内置排除类型（协议自身模型，禁止再次套信封）
     */
    private static final List<String> BUILTIN_EXCLUDED_TYPES =
        List.of(TypedPayloadEnvelope.class.getName(), TypedPayloadEnvelope.class.getPackage().getName());

    /**
     * 内置强制信封类型（全局 Long→String 会改变无目标类型读取结果）
     */
    private static final List<String> BUILTIN_FORCED_TYPES = List.of(Long.class.getName(), Long.TYPE.getName());

    /**
     * 额外排除的类型全限定名
     */
    private final List<String> excludedTypes;

    /**
     * 额外排除的包名
     */
    private final List<String> excludedPackages;

    /**
     * 额外强制信封的类型全限定名
     */
    private final List<String> forcedTypes;

    /**
     * 默认构造：内置排除与强制规则
     */
    public SimpleTypedPayloadPolicy() {
        this(Collections.emptyList(), Collections.emptyList(), Collections.emptyList());
    }

    /**
     * 构建带排除清单的策略
     *
     * @param excludedTypes    排除的类型全限定名集合，可为空
     * @param excludedPackages 排除的包名集合，可为空
     */
    public SimpleTypedPayloadPolicy(List<String> excludedTypes, List<String> excludedPackages) {
        this(excludedTypes, excludedPackages, Collections.emptyList());
    }

    /**
     * 构建带排除与强制清单的策略
     *
     * @param excludedTypes    排除的类型全限定名集合，可为空
     * @param excludedPackages 排除的包名集合，可为空
     * @param forcedTypes      强制信封的类型全限定名集合，可为空
     */
    public SimpleTypedPayloadPolicy(List<String> excludedTypes, List<String> excludedPackages,
        List<String> forcedTypes) {
        this.excludedTypes = excludedTypes == null ? Collections.emptyList() : new ArrayList<>(excludedTypes);
        this.excludedPackages =
            excludedPackages == null ? Collections.emptyList() : new ArrayList<>(excludedPackages);
        this.forcedTypes = forcedTypes == null ? Collections.emptyList() : new ArrayList<>(forcedTypes);
    }

    /**
     * 判断类型是否需要自动套用类型化载荷信封
     *
     * @param type 字段声明类型或运行时类型
     * @return 非 final 类型且未被排除时返回 {@code true}
     */
    @Override
    public boolean shouldEnvelope(Class<?> type) {
        if (type == null || isExcludedType(type)) {
            return false;
        }
        if (type.isPrimitive() || type.isArray() || type.isEnum() || type.isAnnotation()) {
            return false;
        }
        return !Modifier.isFinal(type.getModifiers());
    }

    /**
     * 判断类型是否被排除出自动信封处理
     *
     * @param type 待判断类型
     * @return 被排除返回 {@code true}
     */
    @Override
    public boolean isExcludedType(Class<?> type) {
        if (type == null) {
            return true;
        }
        if (type.isAnnotationPresent(NoTypedPayload.class)) {
            return true;
        }
        String typeName = type.getName();
        for (String builtin : BUILTIN_EXCLUDED_TYPES) {
            if (typeName.equals(builtin) || typeName.startsWith(builtin + ".")) {
                return true;
            }
        }
        if (matchesTypeName(typeName, excludedTypes)) {
            return true;
        }
        for (String excludedPackage : excludedPackages) {
            if (StrUtil.isEmpty(excludedPackage)) {
                continue;
            }
            String pkg = excludedPackage.trim();
            if (typeName.equals(pkg) || typeName.startsWith(pkg + ".")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 判断类型是否在强制信封白名单中
     *
     * @param type 待判断类型
     * @return 强制套信封返回 {@code true}
     */
    @Override
    public boolean isForcedType(Class<?> type) {
        if (type == null || isExcludedType(type)) {
            return false;
        }
        String typeName = type.getName();
        return BUILTIN_FORCED_TYPES.contains(typeName) || matchesTypeName(typeName, forcedTypes);
    }

    /**
     * 判断类型名是否命中配置清单
     *
     * @param typeName 类型全限定名
     * @param names    配置的类型名清单
     * @return 命中返回 {@code true}
     */
    private static boolean matchesTypeName(String typeName, List<String> names) {
        for (String name : names) {
            if (StrUtil.isNotEmpty(name) && typeName.equals(name.trim())) {
                return true;
            }
        }
        return false;
    }
}
