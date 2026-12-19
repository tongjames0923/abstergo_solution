package com.tbs.mq.v2.core;

import com.tbs.mq.v2.enums.MqSendStatusEnum;
import com.tbs.mq.v2.vo.MqMessageIncomeVO;
import com.tbs.mq.v2.vo.MqRecordVO;
import com.tbs.mq.v2.vo.MqSendRecordVO;

import java.io.Serializable;
import java.util.List;

/**
 * 消息记录器接口（v2 记录驱动模型 · 可靠性真源）
 * <p>
 * 统一承载三层记录：消息主记录（接收建档 {@link #record}、按ID回查 {@link #get}、处理段经
 * {@link #openSession} 打开的 {@link IMqRecordSession} 推进状态与失败留痕）、消费台账（会话内
 * {@link IMqRecordSession#recordConsume}）、发送记录（{@link #recordSend}/{@link #updateSend}/{@link #getSend}）；
 * 所有重试、恢复均以该接口的落库记录为准，不依赖厂商死信/重投能力。
 * </p>
 * <p>
 * 处理段写操作统一经记录会话进行：一条消息的处理尝试对应一个会话，状态推进、失败留痕与台账落库在
 * {@link IMqRecordSession#commit()} 内按实现方存储能力一次性提交（DB 实现可映射 Spring 事务，Redis/内存按各自
 * 一致性语义），契约层不暴露事务管理器与事务ID。
 * 消费侧方法以 {@link IMqContext} 为首参按上下文（队列/环境）隔离归属；发送记录按全局唯一 messageId 寻址，
 * 与消费侧主记录同 ID 关联，供对账“已发送未消费”；实现类仅保留存取能力，不得内嵌调度/重投逻辑。
 * </p>
 *
 * @param <R> 厂商原始消息类型（传输层）
 * @param <T> 业务负载类型
 */
public interface IMqRecorder<R, T extends Serializable> {

    /**
     * 获取记录器ID
     * <p>
     * 记录器实例的身份标识，供多记录器共存或按上下文绑定记录器时寻址使用。
     * </p>
     *
     * @return 记录器ID，全局唯一
     */
    Long getRecorderId();

    /**
     * 批量记录消息
     * <p>
     * 返回逐条建档结果，结果项通过 messageId 与入参配对；实现方应为每条入参都返回对应结果项，
     * 上下文侧对配对缺席的条目一律按建档失败处理（宁拒勿漏）。
     * </p>
     *
     * @param context  建档归属的消费上下文（队列级作用域）
     * @param messages 待建档的消息VO批次，不为空
     * @return 逐条建档结果列表，支持部分成功
     */
    List<MqRecordVO<T>> record(IMqContext<R, T> context, List<MqMessageIncomeVO<R, T>> messages);

    /**
     * 打开记录会话
     * <p>
     * 会话绑定当前上下文作用域，覆盖一条消息的完整处理尝试（业务分发 → 台账/终态或 FAILED 留痕；处理中语义由
     * 单飞锁表达，主记录不落中间态）；写入方法只登记操作，commit 前实现方不得向存储发出写入或占用存储事务/连接，
     * 提交由 {@link IMqRecordSession#commit()} 按实现方存储能力完成。
     * </p>
     *
     * @param context 会话归属的消费上下文（队列级作用域）
     * @return 记录会话，不为空
     */
    IMqRecordSession<R, T> openSession(IMqContext<R, T> context);

    /**
     * 按消息ID回查消息主记录
     * <p>
     * 重试扫描/台账回灌场景取回 payload 与原始消息的入口；按当前上下文作用域回查。
     * </p>
     *
     * @param messageId 消息ID
     * @param context   当前上下文
     * @return 消息主记录VO，不存在时由实现方决定返回空或抛异常
     */
    MqMessageIncomeVO<R, T> get(IMqContext<R, T> context, String messageId);

    /**
     * 建档发送记录
     * <p>
     * 以 messageId 为键幂等建档，重复建档保留首条并返回 false；发送前调用，未建档成功不得投递。
     * 发送记录当前仅作留痕：无补发、无扫描枚举能力，超期记录按实现方保留策略淘汰。
     * </p>
     *
     * @param record 发送记录，不为空且 messageId 非空
     * @return true=新建建档成功，false=同 messageId 已存在（保留首条）
     */
    boolean recordSend(MqSendRecordVO<T> record);

    /**
     * 推进发送记录状态
     * <p>
     * 厂商客户端返回后更新为 SENT，异常时更新为 SEND_FAILED 并留异常摘要；记录不存在时忽略。
     * 实现方须保证读改写原子性，避免并发推进丢更新。
     * </p>
     *
     * @param messageId 消息ID
     * @param status    目标状态，见 {@link MqSendStatusEnum}
     * @param error     失败原因，成功时为 null
     */
    void updateSend(String messageId, MqSendStatusEnum status, Exception error);

    /**
     * 按消息ID回查发送记录
     *
     * @param messageId 消息ID
     * @return 发送记录VO，不存在时返回 null
     */
    MqSendRecordVO<T> getSend(String messageId);

}
