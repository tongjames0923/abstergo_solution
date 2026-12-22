package com.tbs.common.data.envelope;

import com.tbs.common.util.base.StrUtil;

/**
 * 类型化载荷类型解析默认实现
 * <p>
 * 按全限定类名经 {@link Class#forName(String)} 解析实现类；类不存在或加载失败返回 {@code null}，
 * 最终可赋值性校验由 {@link TypedPayloadUtils} 统一执行。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public class SimplePayloadTypeResolver implements IPayloadTypeResolver {

    /**
     * 按全限定类名解析实现类
     *
     * @param typeName 信封中的类型标识
     * @return 解析到的实现类，无法解析时返回 {@code null}
     */
    @Override
    public Class<?> resolve(String typeName) {
        if (StrUtil.isEmpty(typeName)) {
            return null;
        }
        try {
            return Class.forName(typeName);
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }
}
