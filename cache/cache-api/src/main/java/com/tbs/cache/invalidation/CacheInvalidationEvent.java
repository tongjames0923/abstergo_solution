package com.tbs.cache.invalidation;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.*;
import java.util.Base64;
import java.util.Optional;

/**
 * 跨服务缓存失效事件
 * <p>
 * 由发起清除的服务发布，其他服务收到后只清除本进程内的缓存副本，共享层（如 Redis）由发布方清除一次即可。
 * 键以 Base64 编码的 Java 序列化字节传输，避免 JSON 对 {@code SimpleKey} 等键类型丢失结构。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CacheInvalidationEvent implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 缓存名称
     */
    private String cacheName;

    /**
     * 缓存键的 Base64 序列化串，{@code null} 表示清空整个缓存
     */
    private String key;

    /**
     * 发布方节点标识，用于接收端忽略自身发布的事件
     */
    private String sourceNodeId;

    /**
     * 用缓存键构造失效事件
     *
     * @param cacheName   缓存名称
     * @param key         缓存键，需可序列化；null 表示整缓存
     * @param sourceNodeId 发布方节点标识
     * @return 失效事件
     */
    public static CacheInvalidationEvent of(String cacheName, Serializable key, String sourceNodeId) {
        return new CacheInvalidationEvent(cacheName, encode(key), sourceNodeId);
    }

    /**
     * 解码缓存键
     *
     * @return 缓存键，空字符串表示整缓存；解码失败时为空 Optional
     */
    public Optional<Serializable> decodeKey() {
        if (key == null) {
            return Optional.empty();
        }
        try {
            byte[] bytes = Base64.getDecoder().decode(key);
            try (ObjectInputStream input = new ObjectInputStream(new ByteArrayInputStream(bytes))) {
                return Optional.ofNullable((Serializable)input.readObject());
            }
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    /**
     * 编码缓存键
     *
     * @param key 缓存键，可为 null
     * @return Base64 序列化串，null 键返回 null
     */
    private static String encode(Serializable key) {
        if (key == null) {
            return null;
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            try (ObjectOutputStream output = new ObjectOutputStream(bytes)) {
                output.writeObject(key);
            }
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception e) {
            throw new IllegalArgumentException("cache key is not serializable: " + key.getClass().getName(), e);
        }
    }
}
