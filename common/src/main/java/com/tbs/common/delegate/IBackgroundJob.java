package com.tbs.common.delegate;

import com.tbs.common.provider.IRouteMeta;
import com.tbs.common.provider.vo.InstanceMeta;

/**
 * 后台定时任务接口
 * <p>
 * 继承 {@link IRouteMeta} 接入 common 注册中心：本地实现可按需覆盖 {@link IRouteMeta#getMeta()} 声明 business/version 坐标，
 * 未覆盖时沿用默认空坐标仍可被全量枚举；远程提供者坐标由 Dubbo {@code group/version} 声明。
 * </p>
 *
 * @author abstergo
 */
public interface IBackgroundJob extends IRouteMeta {

    /**
     * 任务名称
     *
     * @return
     */
    public String name();

    /**
     * 任务描述
     *
     * @return
     */
    public String description();

    /**
     * 执行方法
     */
    void execute();

    @Override
    default InstanceMeta getMeta() {
        return IRouteMeta.super.getMeta().setBusiness("backgroundJob" + name());
    }
}
