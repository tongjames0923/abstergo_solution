package com.tbs.rabbitmqbroadcast.config;

import com.tbs.common.AbstractAutoBeanRegister;
import com.tbs.common.Feature;

/**
 * RabbitMQ广播组件自动注册类
 * <p>
 * 继承自{@link AbstractAutoBeanRegister}，由{@code @EnableTbsRabbitMqBroadcast}导入，
 * 仅扫描RabbitMQ广播专用包，装配广播支持与MQ v2协作链路Bean。
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
public class RabbitMqBroadcastAutoRegister extends AbstractAutoBeanRegister {

    /**
     * 获取注册包名称
     *
     * @return RabbitMQ广播包名称
     */
    @Override
    protected String getPackName() {
        return "RabbitMQ Broadcast Pack";
    }

    /**
     * 获取功能模块
     *
     * @return RabbitMQ功能模块
     */
    @Override
    protected Feature getFeature() {
        return Feature.RABBITMQ;
    }

    /**
     * 获取扫描包路径
     *
     * @return RabbitMQ广播专用包路径
     */
    @Override
    protected String[] getScanningPackages() {
        return new String[] {"com.tbs.rabbitmqbroadcast"};
    }
}
