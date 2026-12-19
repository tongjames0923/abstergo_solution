package com.tbs.mq.v2.core;

import com.tbs.mq.v2.enums.MqMessageStatusEnum;
import com.tbs.mq.v2.vo.MqConsumeVO;

import java.io.Serializable;
import java.util.List;

/**
 * 消息记录会话（v2 记录驱动模型 · 单条消息处理尝试的记录单元工作）
 * <p>
 * 由 {@link IMqRecorder#openSession(IMqContext)} 以单个上下文（队列级作用域）为一条消息的处理尝试打开：
 * 整个处理过程共用一个会话——业务分发、登记台账与 PROCESSED（业务异常时改登记 FAILED 留痕），
 * 最后一次 {@link #commit()} 统一提交（处理中语义由消息级单飞锁表达，主记录不落中间态）。
 * 写入方法仅在会话内登记待提交操作，commit 之前实现方不得向存储发出写入、
 * 也不得占用存储事务/连接，因此业务消费虽发生在会话打开期间，却不处于任何存储事务或锁内，其副作用不可随会话回滚。
 * </p>
 * <p>
 * 提交由实现方按自身存储能力落地（DB 实现可在 commit 内以 Spring 事务一次性写入全部登记操作；内存实现统一生效
 * 且可回滚；Redis 实现按序提交、无跨键事务，部分失败由状态机滞留扫描与重放兜底）。会话由处理线程独占持有，
 * 非线程安全，不可跨线程共享；{@link #commit()} 成功或 {@link #rollback()} 之后会话关闭，写入方法再调用将抛出断言异常。
 * </p>
 *
 * @param <R> 厂商原始消息类型（传输层）
 * @param <T> 业务负载类型
 * @author tongj
 * @since 2.0.0
 */
public interface IMqRecordSession<R, T extends Serializable> {

    /**
     * 登记消息主记录状态推进（提交时生效）
     *
     * @param messageId 消息ID
     * @param flag      目标状态
     */
    void updateFlag(String messageId, MqMessageStatusEnum flag);

    /**
     * 登记主记录置 FAILED 并留痕失败原因（提交时生效）
     *
     * @param messageId 消息ID
     * @param e         失败原因异常
     */
    void errorFlag(String messageId, Exception e);

    /**
     * 登记一批消费台账行（提交时落库）
     *
     * @param record 消费台账批次，空元素忽略
     * @return 本次登记的待落库行数
     */
    int recordConsume(List<MqConsumeVO<T>> record);

    /**
     * 提交会话：按实现方存储能力统一提交会话内登记的操作并关闭会话
     * <p>
     * 不支持跨命令事务的实现（如 Redis）按登记顺序逐条提交，中途失败时已提交部分无法回滚并原样抛出异常，
     * 由主记录状态机与重放兜底；提交失败后会话关闭。
     * </p>
     */
    void commit();

    /**
     * 回滚会话：丢弃尚未提交的操作并关闭会话
     * <p>
     * 会话已提交或已关闭时调用无效果；提交中途失败后调用仅关闭会话，不做补偿。
     * </p>
     */
    void rollback();

}
