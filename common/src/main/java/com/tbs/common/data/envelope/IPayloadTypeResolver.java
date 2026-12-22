package com.tbs.common.data.envelope;

/**
 * 类型化载荷类型解析器
 * <p>
 * 按信封 {@code type} 解析实现类，默认按全限定类名解析（{@link SimplePayloadTypeResolver}）；
 * 业务可通过注册同类型 Bean 替换为白名单/注册表实现，控制可还原的类型范围。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface IPayloadTypeResolver {

    /**
     * 根据类型标识解析实现类
     *
     * @param typeName 信封中的类型标识
     * @return 解析到的实现类，无法解析时返回 {@code null}
     */
    Class<?> resolve(String typeName);
}
