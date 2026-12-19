package com.tbs.mq.db.config;

import com.tbs.common.delegate.IBackgroundJob;
import com.tbs.common.provider.vo.InstanceMeta;
import com.tbs.mq.db.DbMqRecorder;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;

/**
 * MQ 发送记录缓冲刷库后台任务（外部调度触发桥接）
 * <p>
 * 实现 {@link IBackgroundJob}，由外部调度平台（如 xxl-job 的 {@code runningBackGroundJobHandler} 经
 * {@code RunningBackGroundExecutor}）按调度中心配置的周期触发；本组件不持有定时线程、不在内部写死调度周期，
 * 仅负责在触发时调用记录器刷库。记录器本身仍只做缓冲存取与满批触发刷库。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class MqSendFlushBackgroundJob implements IBackgroundJob {

    /**
     * DB 版消息记录器
     */
    private final DbMqRecorder<?, ?> recorder;

    /**
     * 实例标识：作为 RouteMeta 业务坐标后缀，供集中调度器区分同一任务在各实例上的副本
     */
    private final String instanceId;

    /**
     * 构造发送记录刷库后台任务
     *
     * @param recorder   DB 版消息记录器，不为空
     * @param instanceId 当前进程实例标识（应用名 + 主机 + 端口），不为空
     */
    public MqSendFlushBackgroundJob(DbMqRecorder<?, ?> recorder, String instanceId) {
        this.recorder = recorder;
        this.instanceId = instanceId;
    }

    /**
     * 任务名称
     *
     * @return 后台任务注册名
     */
    @Override
    public String name() {
        return "mqSendFlush";
    }

    /**
     * 路由元信息：business 携带实例标识，远端经一次 RouteMeta RPC 即可区分各实例副本
     *
     * @return 实例元信息
     */
    @Override
    public InstanceMeta getMeta() {
        return IBackgroundJob.super.getMeta().setBusiness(name() + "." + instanceId)
            .setClassFullName(getClass().getName());
    }

    /**
     * 任务描述
     *
     * @return 后台任务描述
     */
    @Override
    public String description() {
        return "MQ发送记录缓冲刷库";
    }

    /**
     * 触发一轮发送记录缓冲刷库
     */
    @Override
    public void execute() {
        recorder.flushSendBuffer();
    }

    /**
     * 应用关闭时尽力刷尽残留缓冲
     */
    @PreDestroy
    public void flushOnShutdown() {
        recorder.flushSendBuffer();
        log.debug("[MQ-v2] db send flush background job stopped");
    }

}
