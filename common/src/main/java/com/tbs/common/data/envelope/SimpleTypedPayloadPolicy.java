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
 * 支持按类型全限定名与包名配置排除，用于前端契约、协议帧等特定类型。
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
     * 额外排除的类型全限定名
     */
    private final List<String> excludedTypes;

    /**
     * 额外排除的包名
     */
    private final List<String> excludedPackages;

    /**
     * 默认构造：仅使用内置排除规则
     */
    public SimpleTypedPayloadPolicy() {
        this(Collections.emptyList(), Collections.emptyList());
    }

    /**
     * 构建带排除清单的策略
     *
     * @param excludedTypes    排除的类型全限定名集合，可为空
     * @param excludedPackages 排除的包名集合，可为空
     */
    public SimpleTypedPayloadPolicy(List<String> excludedTypes, List<String> excludedPackages) {
        this.excludedTypes = excludedTypes == null ? Collections.emptyList() : new ArrayList<>(excludedTypes);
        this.excludedPackages = excludedPackages == null ? Collections.emptyList() : new ArrayList<>(excludedPackages);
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
        for (String excludedType : excludedTypes) {
            if (StrUtil.isNotEmpty(excludedType) && typeName.equals(excludedType.trim())) {
                return true;
            }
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
}
