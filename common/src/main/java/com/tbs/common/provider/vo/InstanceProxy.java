package com.tbs.common.provider.vo;

import com.tbs.common.provider.IRegisterContributor;
import com.tbs.common.provider.IRegistryCenter;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class InstanceProxy {
    /**
     * 注册中心
     */
    private IRegistryCenter registryCenter;
    /**
     * 注册贡献者
     */
    private IRegisterContributor contributor;
    /**
     * 服务实例
     */
    private Object instance;
    /**
     * 服务版本
     */
    private String version;
    /**
     * 业务线
     */
    private String business;

    /**
     * 目标类型全限定名
     */
    private String targetTypeFullName;

    /**
     * 接口全限定名
     */
    private String interfaceFullName;

    /**
     * 坐标是否已由注册贡献者解析
     * <p>
     * 远端来源已从提供者 URL 的 group/version 写入坐标时置为 true，枚举阶段据此跳过
     * {@link com.tbs.common.provider.IRouteMeta#getMeta()} 调用，避免对远端实例发起元信息 RPC。
     * </p>
     */
    private boolean coordinatesResolved;
}
