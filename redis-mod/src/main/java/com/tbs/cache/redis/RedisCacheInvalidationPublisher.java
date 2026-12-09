package com.tbs.cache.redis;

import com.tbs.cache.invalidation.CacheInvalidationEvent;
import com.tbs.cache.invalidation.ICacheInvalidationPublisher;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RTopic;
import org.redisson.api.RedissonClient;

/**
 * 基于 Redisson Pub/Sub 的缓存失效发布器
 * <p>
 * 每个进程持有唯一节点标识，发布时写入事件，接收端据此忽略自身消息。
 * Pub/Sub 为即发即弃语义，缓存失效是幂等操作，允许偶发丢失由各服务自身 TTL 兜底。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Slf4j
public class RedisCacheInvalidationPublisher implements ICacheInvalidationPublisher {

    private final String nodeId;

    private final RedissonClient redissonClient;

    private final String channel;

    /**
     * 构造函数
     *
     * @param redissonClient Redisson 客户端
     * @param channel        发布频道
     * @param nodeId         当前进程节点标识
     */
    public RedisCacheInvalidationPublisher(RedissonClient redissonClient, String channel, String nodeId) {
        this.redissonClient = redissonClient;
        this.channel = channel;
        this.nodeId = nodeId;
    }

    /**
     * 获取当前进程节点标识
     *
     * @return 节点标识
     */
    public String getNodeId() {
        return nodeId;
    }

    @Override
    public void publish(CacheInvalidationEvent event) {
        event.setSourceNodeId(nodeId);
        RTopic topic = redissonClient.getTopic(channel);
        long receivers = topic.publish(event);
        log.debug("缓存失效事件已广播: channel={}, cacheName={}, receivers={}", channel, event.getCacheName(),
            receivers);
    }
}
