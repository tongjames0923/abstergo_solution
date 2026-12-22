package com.tbs.push.api.cluster;

import com.tbs.push.model.message.PushMessage;

/**
 * 推送消息集群广播契约
 * <p>
 * 多实例部署时的消息fan-out扩展点：发布端不再只向本机消息源入源，
 * 而是将消息广播给集群内全部实例，由各实例向自己持有的会话执行本机投递。
 * 单机部署不注册本实现，保持本地消息源与分发器的原有行为。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public interface IPushMessageBroadcaster {

    /**
     * 向集群内全部实例广播待分发消息
     * <p>
     * 发布方无需直接向本机会话投递：实现应保证消息最终回到包括发布方在内的
     * 每个实例，由各实例各自对本地会话执行投递。
     * </p>
     *
     * @param message 已补齐标识与入库时间的待分发消息
     */
    void broadcast(PushMessage message);

}
