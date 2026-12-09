package com.tbs.cache.redis;

import com.tbs.cache.invalidation.CacheInvalidationEvent;
import com.tbs.cache.invalidation.ICacheInvalidationHandler;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;
import org.redisson.api.listener.MessageListener;

import java.util.List;
import java.util.Objects;

/**
 * 基于 Redisson Pub/Sub 的缓存失效订阅器
 * <p>
 * 启动后常驻订阅频道，收到事件后交给所有 {@link ICacheInvalidationHandler} 处理，并忽略本节点发布的事件。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public class RedisCacheInvalidationSubscriber {

    private final RedissonClient redissonClient;

    private final String channel;

    private final String nodeId;

    private final List<ICacheInvalidationHandler> handlers;

    private int listenerId;

    /**
     * 构造函数
     *
     * @param redissonClient Redisson 客户端
     * @param channel        订阅频道
     * @param nodeId         当前进程节点标识
     * @param handlers       本地失效处理器集合
     */
    public RedisCacheInvalidationSubscriber(RedissonClient redissonClient, String channel, String nodeId,
        List<ICacheInvalidationHandler> handlers) {
        this.redissonClient = redissonClient;
        this.channel = channel;
        this.nodeId = nodeId;
        this.handlers = handlers;
    }

    /**
     * 启动订阅
     */
    @PostConstruct
    public void subscribe() {
        RTopic topic = redissonClient.getTopic(channel);
        listenerId = topic.addListener(CacheInvalidationEvent.class, new MessageListener<CacheInvalidationEvent>() {
            @Override
            public void onMessage(CharSequence channelName, CacheInvalidationEvent event) {
                if (event == null || Objects.equals(nodeId, event.getSourceNodeId())) {
                    return;
                }
                for (ICacheInvalidationHandler handler : handlers) {
                    try {
                        handler.handle(event);
                    } catch (Exception e) {
                        log.error("缓存失效事件处理失败: channel={}, cacheName={}, handler={}", channelName,
                            event.getCacheName(), handler.getClass().getName(), e);
                    }
                }
            }
        });
        log.info("缓存失效订阅已启动: channel={}, handlers={}", channel, handlers.size());
    }

    /**
     * 停止订阅
     */
    @PreDestroy
    public void unsubscribe() {
        redissonClient.getTopic(channel).removeListener(listenerId);
        log.info("缓存失效订阅已停止: channel={}", channel);
    }
}
