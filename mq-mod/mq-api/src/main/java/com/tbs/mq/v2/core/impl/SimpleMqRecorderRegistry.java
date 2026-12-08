package com.tbs.mq.v2.core.impl;

import com.tbs.common.IStartup;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.core.IMqRecorderRegistry;
import com.tbs.mq.v2.impl.InMemoryMqRecorder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简单消息记录器注册表
 */
@Slf4j
@ConditionalOnMissingBean(IMqRecorderRegistry.class)
@Component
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

    @Override
    public IMqRecorder getRecorder(Long contextId) {
        Long recorderId = bindMap.get(contextId);
        return recorderMap.getOrDefault(recorderId, inMemoryMqRecorder);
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
