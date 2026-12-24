package com.tbs.web.generic;

import org.springframework.security.core.userdetails.UserDetails;

/**
 * 匿名（无需认证）泛化接口控制器
 * <p>
 * 仅承接 {@code needAuth=false} 的实例，当前用户恒为 {@code null}（实例内部不再做登录校验）。
 * </p>
 * <p>
 * 本类属于旧泛化调用链路；新链路用独立的匿名入口控制器，不再经过本类层级。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 * @deprecated 自 1.8 起废弃，计划在下个大版本移除。旧匿名维度的信封式入口基类。替代：{@link AbstractGenericInvokeController} 及其匿名子类；
 * 旧入口无调用量后的首个发布版本移除。
 */
@Deprecated(since = "1.8", forRemoval = true)
public abstract class AbstractNoAuthGenericApiController extends AbstractGenericApiController {
    /**
     * 判断实例是否允许匿名调用
     *
     * @param instance 泛化 API 实例
     * @return 实例不要求认证时返回 {@code true}
     */
    @Override
    protected boolean support(AbstractGenericApiInstance instance) {
        return !instance.isNeedAuth();
    }

    /**
     * 匿名链路不注入当前用户
     *
     * @return 恒为 {@code null}
     */
    @Override
    protected UserDetails getCurrentUser() {
        return null;
    }
}
