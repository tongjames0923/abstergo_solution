package com.tbs.mq.db.config.property;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.Date;

/**
 * MQ 记录清理配置属性
 * <p>
 * 绑定前缀 {@code tbs.mq.clean}，参数化清理任务 {@code clean} 的过期分界时间。
 * 两种方式二选一：{@link #availableTime} 显式指定绝对分界时间（优先），否则按 {@link #retentionDays}
 * 以 {@code now - retentionDays} 动态计算。不加 {@code @Component}，由 {@code MqDbAutoConfiguration}
 * 经 {@code @EnableConfigurationProperties} 显式激活。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@ConfigurationProperties("tbs.mq.clean")
public class MqRecordCleanProperty {

    /**
     * 记录保留天数：未指定 {@link #availableTime} 时按 now - retentionDays 计算过期分界时间。
     * 默认 7 天，覆盖发送记录最长保留期（PENDING/SEND_FAILED 7 天）。
     */
    private int retentionDays = 7;

    /**
     * 过期分界时间（绝对时间，格式 yyyy-MM-dd HH:mm:ss 或 ISO-8601）：配置后优先于 {@link #retentionDays}，
     * 用于一次性清理到指定时间点；为空则按保留天数动态计算。
     */
    private Date availableTime;

    /**
     * 清理节流间隔（毫秒）：后台任务由时间轮高频轮询触发，距上次实际清理不足该间隔时直接跳过，
     * 避免反复全表扫描删除压垮数据库。默认 1 天，非正数按 1 天处理。
     */
    private long cleanIntervalMillis = 24L * 60 * 60 * 1000;
}
