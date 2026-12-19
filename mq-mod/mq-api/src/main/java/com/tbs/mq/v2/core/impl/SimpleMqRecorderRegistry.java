package com.tbs.mq.v2.core.impl;

import com.tbs.common.error.AssertUtil;
import com.tbs.mq.v2.core.IMqContext;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.core.IMqRecorderRegistry;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 简单消息记录器注册表
 * <p>
 * 由使用方 config 以 {@code @Bean} 显式装配，不依赖组件扫描。首次解析时从 Spring 容器收集全部
 * {@link IMqRecorder} Bean 并按记录器ID登记，供上下文按 {@link IMqContext#getRecorderId()}
 * 声明的记录器ID寻址；未找到即抛出断言异常（启动阶段失败），不回落任何默认实现。
 * </p>
 */
@Slf4j
public class SimpleMqRecorderRegistry implements IMqRecorderRegistry, ApplicationContextAware {

    /**
     * 记录器ID与记录器映射
     */
    private final Map<Long, IMqRecorder> recorderMap = new ConcurrentHashMap<>();

    /**
     * Spring 容器，用于按需收集容器内的记录器 Bean
     */
    private ApplicationContext applicationContext;

    /**
     * 容器内记录器是否已收集完成
     */
    private volatile boolean loaded;

    /**
     * 注入 Spring 容器，供首次解析时收集记录器 Bean
     *
     * @param applicationContext Spring 容器
     */
    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    /**
     * 注册记录器，同记录器ID重复注册时保留先注册者并告警
     *
     * @param recorder 消息记录器
     */
    @Override
    public void register(IMqRecorder recorder) {
        AssertUtil.isTrueSystemError(recorder == null || recorder.getRecorderId() == null)
            .i18n("mq.v2.recorder.id.required").throwIt();
        IMqRecorder previous = recorderMap.putIfAbsent(recorder.getRecorderId(), recorder);
        if (previous != null && previous != recorder) {
            log.warn("[MQ-v2] duplicate recorderId registered, recorderId={}, keep={}, drop={}",
                recorder.getRecorderId(), previous.getClass().getName(), recorder.getClass().getName());
        }
    }

    /**
     * 注销记录器
     *
     * @param recorder 消息记录器
     */
    @Override
    public void unregister(IMqRecorder recorder) {
        if (recorder != null && recorder.getRecorderId() != null) {
            recorderMap.remove(recorder.getRecorderId(), recorder);
        }
    }

    /**
     * 按记录器ID解析记录器：未注册即抛出断言异常，不回落默认实现
     *
     * @param recorderId 记录器ID
     * @return 记录器，不为空
     */
    @Override
    public IMqRecorder getRecorder(Long recorderId) {
        ensureLoaded();
        IMqRecorder recorder = recorderId == null ? null : recorderMap.get(recorderId);
        AssertUtil.isTrueSystemError(recorder == null).i18n("mq.v2.recorder.not.found").params(recorderId).throwIt();
        log.debug("[MQ-v2] recorder registry resolve, recorderId={}, recorder={}", recorderId,
            recorder.getClass().getName());
        return recorder;
    }

    /**
     * 首次解析时收集容器内全部记录器 Bean：在上下文启动阶段调用，记录器缺失即启动失败
     */
    private void ensureLoaded() {
        if (loaded || applicationContext == null) {
            return;
        }
        synchronized (this) {
            if (loaded) {
                return;
            }
            applicationContext.getBeansOfType(IMqRecorder.class).values().forEach(this::register);
            loaded = true;
            log.info("[MQ-v2] recorder registry loaded, size={}", recorderMap.size());
        }
    }
}
