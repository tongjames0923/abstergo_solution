package com.tbs.logging.v2;

import com.tbs.common.delegate.IBackgroundJob;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * 日志记录缓冲刷库后台任务（外部调度触发桥接）
 * <p>
 * 实现 {@link IBackgroundJob}，由外部调度平台（如 xxl-job 的 {@code runningBackGroundJobHandler} 经
 * {@code RunningBackGroundExecutor}）按配置周期触发；本组件不持有定时线程、不在内部写死调度周期，
 * 仅负责触发时调用 {@link LoggingRecordConsumer#flushBuffer()}。消费者本身仍只负责缓冲与满批/flush 信号刷库。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class LoggingRecordFlushBackgroundJob implements IBackgroundJob {

    /**
     * 日志记录消费者
     */
    private final LoggingRecordConsumer consumer;

    /**
     * 构造日志记录刷库后台任务
     *
     * @param consumer 日志记录消费者，不为空
     */
    public LoggingRecordFlushBackgroundJob(LoggingRecordConsumer consumer) {
        this.consumer = consumer;
    }

    /**
     * 任务名称
     *
     * @return 后台任务注册名
     */
    @Override
    public String name() {
        return "loggingRecordFlush";
    }

    /**
     * 任务描述
     *
     * @return 后台任务描述
     */
    @Override
    public String description() {
        return "日志记录缓冲刷库";
    }

    /**
     * 触发一轮日志记录缓冲刷库
     */
    @Override
    public void execute() {
        consumer.flushBuffer();
    }

    /**
     * 应用关闭时尽力刷尽残留缓冲
     */
    @PreDestroy
    public void flushOnShutdown() {
        consumer.flushBuffer();
        log.debug("[MQ-v2][log] flush background job stopped");
    }

}
