package com.tbs.app.controller.publics;

import com.tbs.app.service.GenericApiConfigLoader;
import com.tbs.web.generic.AbstractGenericInvokeController;
import com.tbs.web.generic.config.GenericApiConfig;
import jakarta.annotation.Resource;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 配置驱动的泛化调用控制器（免认证）
 * <p>
 * 匿名入口，与旧的 {@code POST /public/genric/invoke} 并存。登记为需要认证的 API 不允许走本入口， 该约束由
 * Service 层断言保证；当前用户恒为 {@code null}，因此 {@code need_auth=true} 的配置在实例编排里也会被拦截。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@RestController
@RequestMapping("/public/genric")
public class PublicGenricInvokeController extends AbstractGenericInvokeController {

	@Resource
	private GenericApiConfigLoader genericApiConfigLoader;

	/**
	 * 加载匿名可调用的泛化 API 配置
	 * <p>
	 * 仅已发布且启用的配置可调用；{@code need_auth=true} 的登记项在加载阶段即被拒绝。
	 * </p>
	 *
	 * @param apiId API 标识
	 * @return 匿名可调用的泛化 API 配置
	 */
	@Override
	protected GenericApiConfig loadApiConfig(String apiId) {
		return genericApiConfigLoader.loadPublicInvokable(apiId);
	}

	/**
	 * 匿名入口不注入当前用户
	 *
	 * @return 恒为 {@code null}
	 */
	@Override
	protected UserDetails getCurrentUser() {
		return null;
	}

	/**
	 * 获取操作日志业务名称
	 *
	 * @return 业务名称
	 */
	@Override
	public String getBusinessName() {
		return "公开泛化调用接口";
	}
}
