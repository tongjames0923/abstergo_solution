package com.tbs.redisbroadcast.config;

import com.tbs.common.AbstractAutoBeanRegister;
import com.tbs.common.Feature;

/**
 * Redis广播组件自动注册类
 * <p>
 * 继承自{@link AbstractAutoBeanRegister}，由{@code @EnableTbsRedisBroadcast}导入，
 * 仅扫描Redis广播专用包，装配Redis事件广播支持Bean。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
public class RedisBroadcastAutoRegister extends AbstractAutoBeanRegister {

    /**
     * 获取注册包名称
     *
     * @return Redis广播包名称
     */
    @Override
    protected String getPackName() {
        return "Redis Broadcast Pack";
    }

    /**
     * 获取功能模块
     *
     * @return Redis功能模块
     */
    @Override
    protected Feature getFeature() {
        return Feature.REDIS;
    }

    /**
     * 获取扫描包路径
     *
     * @return Redis广播专用包路径
     */
    @Override
    protected String[] getScanningPackages() {
        return new String[] {"com.tbs.redisbroadcast"};
    }
}
