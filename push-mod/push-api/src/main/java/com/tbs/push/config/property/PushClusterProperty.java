package com.tbs.push.config.property;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 推送集群广播配置属性类
 * <p>
 * 通过@ConfigurationProperties注解绑定tbs.push.cluster前缀的配置属性，
 * 控制多实例部署时消息发布是否走集群广播与订阅者的投递模式。
 * 不使用@Component注册，改由PushSupportConfig经@EnableConfigurationProperties显式激活。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@ConfigurationProperties("tbs.push.cluster")
public class PushClusterProperty {

    /**
     * 是否启用集群广播
     * <p>
     * 开启后发布走IPushMessageBroadcaster集群广播（须存在实现Bean，否则启动失败），
     * 每台实例收到广播后只向本机会话投递；关闭时保持单机本地发布与消息源分发行为。
     * </p>
     */
    private boolean enabled = false;

    /**
     * 广播事件是否异步投递订阅者
     * <p>
     * true时广播事件在订阅者线程池执行，避免本机投递占用事件分发线程；默认true。
     * </p>
     */
    private boolean async = true;

}
