package com.tbs.web.generic;

import com.tbs.web.security.util.AuthUtil;
import org.springframework.security.core.userdetails.UserDetails;

/**
 * 需认证的泛化接口控制器
 * <p>
 * 仅承接 {@code needAuth=true} 的实例，当前用户由 {@link AuthUtil} 从认证上下文获取。
 * </p>
 * <p>
 * 本类属于旧泛化调用链路；新链路的认证入口沿用同一套 {@link AuthUtil} 与预认证 Bean，但不再经过本类层级。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 * @deprecated 自 1.8 起废弃，计划在下个大版本移除。旧认证维度的信封式入口基类。替代：{@link AbstractGenericInvokeController} 及其具体子类；
 * 旧入口无调用量后的首个发布版本移除。
 */
@Deprecated(since = "1.8", forRemoval = true)
public abstract class AbstractAuthGenericApiController extends AbstractGenericApiController {
    /**
     * 判断实例是否要求认证
     *
     * @param instance 泛化 API 实例
     * @return 实例要求认证时返回 {@code true}
     */
    @Override
    protected boolean support(AbstractGenericApiInstance instance) {
        return instance.isNeedAuth();
    }

    /**
     * 从认证上下文读取当前用户
     *
     * @return 当前登录用户
     */
    @Override
    protected UserDetails getCurrentUser() {
        return AuthUtil.getInstance().getCurrentUser();
    }
}
