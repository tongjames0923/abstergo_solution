package com.tbs.logging.config;

import com.tbs.common.delegate.IBackgroundJob;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.framework.SpringUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;

/**
 * 日志服务本地后台任务触发器（Spring Schedule 定时触发）
 * <p>
 * 日志服务未接入 xxl-job，无法由 {@code RunningBackGroundExecutor} 驱动 {@link IBackgroundJob}；
 * 当前暂由 Spring {@link Scheduled} 固定延迟（5 秒）遍历执行容器内全部 {@link IBackgroundJob} Bean
 * （如日志缓冲刷库、MQ 发送流水刷库），后续 async 调度重构后再替换。组件本身不承载业务逻辑，仅代替外部调度平台做触发。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class LoggingLocalBackgroundJobTrigger {

    /**
     * 本地触发间隔（毫秒）
     */
    private static final long TRIGGER_INTERVAL_MILLIS = 30000L;

    /**
     * 定时触发容器内全部后台任务，单个任务异常隔离不影响其他任务
     */
    @Scheduled(fixedDelay = TRIGGER_INTERVAL_MILLIS)
    public void trigger() {
        var jobs = SpringUtil.getBeansByTypeSafe(IBackgroundJob.class);
        if (CollUtil.isEmpty(jobs)) {
            log.debug("[Logging] no background job found");
            return;
        }
        for (IBackgroundJob job : jobs) {
            try {
                job.execute();
            } catch (Exception e) {
                log.error("[Logging] background job execute error, name={}", job.name(), e);
            }
        }
    }

}
