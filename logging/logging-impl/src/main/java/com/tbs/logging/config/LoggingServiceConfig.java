package com.tbs.logging.config;

import com.tbs.app.service.log.ISystemLogService;
import com.tbs.common.data.ITableDataHandler;
import com.tbs.common.delegate.IBackgroundJob;
import com.tbs.logging.core.ILogExtractor;
import com.tbs.logging.form.LoggingRecordForm;
import com.tbs.logging.impl.DbLogExtractor;
import com.tbs.logging.impl.RemoteTableDataOperator;
import com.tbs.logging.impl.SimpleSystemLogServiceImpl;
import com.tbs.logging.v2.*;
import com.tbs.mq.v2.consume.IConsumerRegistry;
import com.tbs.mq.v2.core.IMqMessageMonopolizer;
import com.tbs.mq.v2.core.IMqMessageProcessor;
import com.tbs.mq.v2.core.IMqMessageReceiver;
import com.tbs.mq.v2.impl.InMemoryConsumerRegistry;
import com.tbs.redis.mq.RedisMqMessageMonopolizer;
import com.tbs.shared.mapper.SystemOperateMapper;
import org.apache.dubbo.config.annotation.DubboService;
import org.springframework.amqp.core.Message;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class LoggingServiceConfig {

    /**
     * 泛化调用演示服务的业务分区（Dubbo group），与登记配置行的 business 取值一致
     */
    private static final String STANDALONE_DEMO_GROUP = "demo";

    @Bean
    public ILogExtractor logExtractor() {
        return new DbLogExtractor();
    }

    @Bean
    @DubboService
    public ISystemLogService logService() {
        return new SimpleSystemLogServiceImpl();
    }

    /**
     * 远程表格数据操作器
     * <p>
     * 以 Dubbo 服务形式导出 {@link ITableDataHandler}（接口级注册）。消费方经注册中心的逐实例枚举 可将其列入处理器选项，也可按 (接口, business, version) 构建 Dubbo
     * 集群引用后直接调用。
     * </p>
     *
     * @return 表格数据处理器远程实现
     */
    @Bean
    @DubboService
    public ITableDataHandler remoteTableDataOperator() {
        return new RemoteTableDataOperator();
    }

    // ==================== MQ v2 记录驱动模型 · 日志消费链路（v1 DbLogWriter 已下线，v2 全面接管） ====================
    // 说明：以下协作者刻意不加 @Component，集中由本 config 装配，避免与框架侧扫描注册重复；
    // 记录器选用 DB 实现（mq-db 引入即自动装配 DbMqRecorder，主记录/台账/发送记录落表、重启不丢），由上下文声明记录器ID后从注册表解析；
    // 单飞抢占器选用 Redis 实现（跨实例互斥）；消费者注册表仍为进程内实现（注册的是宿主消费者对象，无法跨实例序列化）。

    /**
     * 日志 v2 消息单飞抢占器（Redis 实现，保证同一消息在集群内不被并行重处理）
     *
     * @return 抢占器，按上下文ID + messageId 加分布式锁
     */
    @Bean
    public IMqMessageMonopolizer loggingRecordMonopolizer() {
        return new RedisMqMessageMonopolizer();
    }

    /**
     * 日志 v2 消费者注册表（内存实现，按负载类型路由消费者）
     *
     * @return 注册表
     */
    @Bean
    public IConsumerRegistry loggingRecordConsumerRegistry() {
        return new InMemoryConsumerRegistry();
    }

    /**
     * 日志 v2 消息接收器（接收段），记录器按上下文声明的记录器ID从注册表解析
     *
     * @return 接收器
     */
    @Bean
    public IMqMessageReceiver<Message, LoggingRecordForm> loggingRecordReceiver() {
        return new LoggingRecordMessageReceiver();
    }

    /**
     * 日志 v2 消息分发器（分发段），消费者注册表由父类字段按类型注入
     *
     * @return 分发器
     */
    @Bean
    public IMqMessageProcessor<Message, LoggingRecordForm> loggingRecordProcessor() {
        return new LoggingRecordMessageProcessor();
    }

    /**
     * 日志 v2 消费者（承载缓冲+批量入库），创建即注册进注册表，供分发段按负载类型回查
     *
     * @param mapper                        日志数据访问
     * @param loggingRecordConsumerRegistry 消费者注册表
     * @return 日志消费者
     */
    @Bean
    public LoggingRecordConsumer loggingRecordConsumer(SystemOperateMapper mapper,
        IConsumerRegistry loggingRecordConsumerRegistry) {
        LoggingRecordConsumer consumer = new LoggingRecordConsumer(mapper);
        loggingRecordConsumerRegistry.register(consumer, LoggingRecordForm.class);
        return consumer;
    }

    /**
     * 日志记录缓冲刷库后台任务：实现 IBackgroundJob，由外部调度平台按周期触发刷库
     *
     * @param loggingRecordConsumer 日志记录消费者
     * @return 刷库后台任务
     */
    @Bean
    public LoggingRecordFlushBackgroundJob loggingRecordFlushBackgroundJob(
        LoggingRecordConsumer loggingRecordConsumer) {
        return new LoggingRecordFlushBackgroundJob(loggingRecordConsumer);
    }

    /**
     * 本地后台任务触发器：日志服务未接入 xxl-job 时，由本地线程周期触发容器内 IBackgroundJob Bean；
     * 若宿主已引入 xxl-job 驱动（存在 RunningBackGroundExecutor），则不装配，避免双调度
     *
     * @return 本地后台任务触发器
     */
    @Bean
    @ConditionalOnMissingClass("com.tbs.xxl.executor.RunningBackGroundExecutor")
    public LoggingLocalBackgroundJobTrigger loggingLocalBackgroundJobTrigger() {
        return new LoggingLocalBackgroundJobTrigger();
    }

    /**
     * 日志 v2 消费上下文：自装配监听容器 + 建档确认全链路，接管原队列 {@code systemLog}
     *
     * @return 消费上下文
     */
    @Bean
    @DependsOn("loggingRecordConsumer")
    public LoggingRecordRabbitMqContext loggingRecordContext() {
        return new LoggingRecordRabbitMqContext();
    }

    @Bean
    @DubboService
    public IBackgroundJob logFlushJob(LoggingRecordConsumer loggingRecordConsumer) {
        return new IBackgroundJob() {
            @Override
            public String name() {
                return "logging flush job";
            }

            @Override
            public String description() {
                return "日志刷写";
            }

            @Override
            public void execute() {
                loggingRecordConsumer.flushBufferQuietly();
            }

        };
    }
}
