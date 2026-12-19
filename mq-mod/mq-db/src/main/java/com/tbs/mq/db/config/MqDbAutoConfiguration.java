package com.tbs.mq.db.config;

import com.tbs.mq.db.DbMqRecorder;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * MQ v2 DB 记录器自动配置
 * <p>
 * 通过 {@code META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports} 生效，
 * 引入 {@code mq-db} 依赖即自动装配：扫描本模块 Mapper 包并装配 {@link DbMqRecorder} Bean
 * （记录器ID {@link DbMqRecorder#RECORDER_ID}，可被使用方自定义 Bean 覆盖）。
 * 宿主需将实体包 {@code com.tbs.mq.db.entity} 纳入 {@code jkit.sql.auto.packages}（或迁移脚本管理表结构），
 * 上下文在 {@code getRecorderId()} 中声明该记录器ID即可完成切换。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@AutoConfiguration
@MapperScan(basePackages = "com.tbs.mq.db.mapper")
public class MqDbAutoConfiguration {

    /**
     * DB 版消息记录器 Bean：主记录/消费台账/发送记录落库，记录会话提交映射 Spring 事务
     *
     * @return DB 版消息记录器
     */
    @Bean
    @ConditionalOnMissingBean(DbMqRecorder.class)
    public DbMqRecorder dbMqRecorder() {
        return new DbMqRecorder();
    }

    /**
     * 发送记录缓冲刷库后台任务 Bean：实现 {@code IBackgroundJob}，由外部调度平台按周期触发刷库
     *
     * @param dbMqRecorder DB 版消息记录器
     * @return 刷库后台任务
     */
    @Bean
    @ConditionalOnMissingBean(MqSendFlushBackgroundJob.class)
    public MqSendFlushBackgroundJob mqSendFlushBackgroundJob(DbMqRecorder<?, ?> dbMqRecorder) {
        return new MqSendFlushBackgroundJob(dbMqRecorder);
    }

}
