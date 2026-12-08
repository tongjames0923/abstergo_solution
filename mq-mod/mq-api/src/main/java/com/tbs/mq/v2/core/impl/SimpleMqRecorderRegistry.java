package com.tbs.mq.v2.core.impl;

import com.tbs.common.IStartup;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.core.IMqRecorderRegistry;
import com.tbs.mq.v2.impl.InMemoryMqRecorder;
import lombok.extern.slf4j.Slf4j;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简单消息记录器注册表
 * <p>
 * 由使用方 config 以 {@code @Bean} 显式装配，不依赖组件扫描。
 * </p>
 */
@Slf4j
public class SimpleMqRecorderRegistry implements IMqRecorderRegistry, IStartup {

    /**
     * 记录器ID与记录器映射
     */
    private final Map<Long, IMqRecorder> recorderMap = new ConcurrentHashMap<>();

    /**
     * 上下文ID与记录器ID映射
     */
    private final Map<Long, Long> bindMap = new ConcurrentHashMap<>();

    /**
     * 默认内存记录器
     */
    private final InMemoryMqRecorder inMemoryMqRecorder = new InMemoryMqRecorder();

    public SimpleMqRecorderRegistry() {
        log.info("SimpleMqRecorderRegistry init");
    }

    @Override
    public void register(IMqRecorder recorder) {
        recorderMap.put(recorder.getRecorderId(), recorder);
    }

    @Override
    public void unregister(IMqRecorder recorder) {
        recorderMap.remove(recorder.getRecorderId());
    }

    @Override
    public void bindRecorder(Long contextId, Long recorder) {
        bindMap.put(contextId, recorder);
    }

    @Override
    public void unbindRecorder(Long contextId) {
        bindMap.remove(contextId);
    }

    /**
     * 按上下文ID解析记录器：未绑定或绑定失效时回落默认内存记录器
     *
     * @param contextId 上下文ID，可为空
     * @return 记录器，不为空
     */
    @Override
    public IMqRecorder getRecorder(Long contextId) {
        Long recorderId = contextId == null ? null : bindMap.get(contextId);
        IMqRecorder recorder = recorderId == null ? null : recorderMap.get(recorderId);
        log.debug("[MQ-v2] recorder registry resolve, contextId={}, recorderId={}, source={}", contextId, recorderId,
            recorder == null ? "in-memory fallback" : "registered");
        return recorder == null ? inMemoryMqRecorder : recorder;
    }

    @Override
    public void startUp() throws RuntimeException {
        log.info("SimpleMqRecorderRegistry startUp");
        var recorders = SpringUtil.getBeansOfType(IMqRecorder.class);
        recorders.forEach((recorderId, recorder) -> {
            log.info("SimpleMqRecorderRegistry register recorder: {}", recorder.getRecorderId());
            register(recorder);
        });
    }
}
