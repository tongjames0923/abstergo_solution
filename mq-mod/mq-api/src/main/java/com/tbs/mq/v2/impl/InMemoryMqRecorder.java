package com.tbs.mq.v2.impl;

import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.mq.v2.core.IMqContext;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.enums.MqMessageStatusEnum;
import com.tbs.mq.v2.enums.MqSendStatusEnum;
import com.tbs.mq.v2.vo.MqConsumeVO;
import com.tbs.mq.v2.vo.MqMessageIncomeVO;
import com.tbs.mq.v2.vo.MqRecordVO;
import com.tbs.mq.v2.vo.MqSendRecordVO;
import lombok.extern.slf4j.Slf4j;

import java.io.Serializable;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 消息记录器的内存基本实现（v2 记录驱动模型 · 可靠性真源的进程内落地）
 * <p>
 * 以"上下文ID"为一级作用域隔离不同队列的归属，进程内维护两层记录，另按 messageId 单列发送记录：
 * <ul>
 *     <li>主记录：{@code contextId → (messageId → MqMessageVO)}，{@link #record} 建档（幂等：同 ID 重复建档
 *     保留首条并仍回成功）、{@link #updateFlag} 推进状态、{@link #errorFlag} 置 FAILED 并留痕异常、{@link #get} 回查；</li>
 *     <li>消费台账：{@code contextId → List<MqConsumeVO>}，{@link #recordConsume} 追加每次分发的成/败行。</li>
 *     <li>发送记录：{@code messageId → MqSendRecordVO}，{@link #recordSend} 建档、{@link #updateSend} 推进状态、
 *     {@link #getSend} 回查时按状态推进时间过滤：PENDING/SEND_FAILED 保留 7 天，SENT 保留 3 天，超期直接移除。</li>
 * </ul>
 * 事务方法沿用接口默认的 no-op（内存无跨语句原子性需求）。所有结构均为并发安全容器，适配接收线程与处理线程并发访问。
 * </p>
 * <p>
 * 定位为单机/开发/自检用开箱即用实现，进程重启后记录清空、不跨实例共享；生产环境应替换为基于 DB 的
 * 记录器实现（主记录 + 台账两张表、事务与重试扫描）。
 * </p>
 *
 * @param <R> 厂商原始消息类型（传输层）
 * @param <T> 业务负载类型
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class InMemoryMqRecorder<R, T extends Serializable> implements IMqRecorder<R, T> {

    /**
     * 缺省作用域桶：当上下文未提供上下文ID时归入此桶，避免以 null 作并发Map键
     */
    private static final Long NULL_SCOPE = Long.MIN_VALUE;

    /**
     * 关键发送记录保留时长：PENDING / SEND_FAILED
     */
    private static final Duration SEND_KEY_RETENTION = Duration.ofDays(7);

    /**
     * 已完成发送记录保留时长：SENT
     */
    private static final Duration SEND_DONE_RETENTION = Duration.ofDays(3);

    public static final Long DEFAULT_RECORDER_ID = 10001L;

    /**
     * 记录器身份ID，多记录器共存时用于寻址，默认为 0
     */
    private Long recorderId = DEFAULT_RECORDER_ID;

    /**
     * 主记录存储：上下文ID → (messageId → 消息主记录VO)
     */
    private final Map<Long, Map<String, MqMessageIncomeVO<R, T>>> mainRecords = new ConcurrentHashMap<>();

    /**
     * 失败留痕：上下文ID → (messageId → 最近一次失败异常)
     */
    private final Map<Long, Map<String, Exception>> errorStore = new ConcurrentHashMap<>();

    /**
     * 消费台账：上下文ID → 台账行列表（追加式，供回灌/排查读取）
     */
    private final Map<Long, List<MqConsumeVO<T>>> consumeLedgers = new ConcurrentHashMap<>();

    /**
     * 发送记录：messageId → 发送记录VO，全局寻址，与消费侧主记录同 ID 关联
     */
    private final Map<String, MqSendRecordVO<T>> sendRecords = new ConcurrentHashMap<>();

    /**
     * 获取记录器ID
     *
     * @return 记录器ID
     */
    @Override
    public Long getRecorderId() {
        return recorderId;
    }

    /**
     * 批量建档：逐条落入上下文作用域的主记录表，按 messageId 幂等去重，返回与入参逐条配对的结果
     *
     * @param context  建档归属的消费上下文（队列级作用域）
     * @param messages 待建档的消息VO批次
     * @return 逐条建档结果列表；messageId 缺失的条目回失败结果（宁拒勿漏）
     */
    @Override
    public List<MqRecordVO<T>> record(IMqContext<R, T> context, List<MqMessageIncomeVO<R, T>> messages) {
        List<MqRecordVO<T>> results = new LinkedList<>();
        if (CollUtil.isEmpty(messages)) {
            log.debug("[MQ-v2] recorder.record skip empty batch, scope={}", scopeKey(context));
            return results;
        }
        Map<String, MqMessageIncomeVO<R, T>> store = mainStoreOf(context);
        int created = 0;
        int duplicated = 0;
        for (MqMessageIncomeVO<R, T> vo : messages) {
            log.debug("[MQ-v2] recorder.record content, vo={}", vo);
            MqRecordVO<T> result = new MqRecordVO<>();
            if (vo == null || StrUtil.isEmpty(vo.getMessageId())) {
                result.setMessageId(vo == null ? null : vo.getMessageId());
                result.setSuccess(false);
                result.setException(new IllegalStateException("in-memory record requires a non-empty messageId"));
                results.add(result);
                log.debug("[MQ-v2] recorder.record reject blank messageId, scope={}", scopeKey(context));
                continue;
            }
            boolean isNew = store.putIfAbsent(vo.getMessageId(), vo) == null;
            if (isNew) {
                created++;
            } else {
                duplicated++;
            }
            result.setMessageId(vo.getMessageId());
            result.setBody(vo.getPayload());
            result.setSuccess(true);
            results.add(result);
            log.debug("[MQ-v2] recorder.record {}, scope={}, messageId={}", isNew ? "created" : "duplicated",
                scopeKey(context), vo.getMessageId());
        }
        log.debug("[MQ-v2] recorder.record done, scope={}, total={}, created={}, duplicated={}", scopeKey(context),
            messages.size(), created, duplicated);
        return results;
    }

    /**
     * 推进主记录状态
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @param flag      目标状态
     */
    @Override
    public void updateFlag(IMqContext<R, T> context, String messageId, MqMessageStatusEnum flag) {
        if (flag == null || StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] recorder.updateFlag skip, blank flag/messageId, scope={}, messageId={}",
                scopeKey(context), messageId);
            return;
        }
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(messageId);
        if (vo != null) {
            vo.setFlag(flag.getCode());
            log.debug("[MQ-v2] recorder.updateFlag to {}, scope={}, messageId={}, vo={}", flag, scopeKey(context),
                messageId, vo);
        } else {
            log.debug("[MQ-v2] recorder.updateFlag miss, scope={}, messageId={}", scopeKey(context), messageId);
        }
    }

    /**
     * 置主记录为 FAILED 并留痕失败原因
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @param e         失败原因异常
     */
    @Override
    public void errorFlag(IMqContext<R, T> context, String messageId, Exception e) {
        if (StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] recorder.errorFlag skip, blank messageId, scope={}", scopeKey(context));
            return;
        }
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(messageId);
        if (vo != null) {
            vo.setFlag(MqMessageStatusEnum.FAILED.getCode());
        }
        errorStoreOf(context).put(messageId, e);
        log.debug("[MQ-v2] recorder.errorFlag to FAILED, scope={}, messageId={}, vo={}, error={}", scopeKey(context),
            messageId, vo, e);
    }

    /**
     * 批量追加消费台账行
     *
     * @param context 当前上下文
     * @param record  消费台账批次
     * @return 追加的行数
     */
    @Override
    public int recordConsume(IMqContext<R, T> context, List<MqConsumeVO<T>> record) {
        if (CollUtil.isEmpty(record)) {
            log.debug("[MQ-v2] recorder.recordConsume skip empty ledger, scope={}", scopeKey(context));
            return 0;
        }
        List<MqConsumeVO<T>> ledger =
            consumeLedgers.computeIfAbsent(scopeKey(context), k -> new CopyOnWriteArrayList<>());
        ledger.addAll(record);
        log.debug("[MQ-v2] recorder.recordConsume append {} rows, scope={}, ledgerSize={}, rows={}", record.size(),
            scopeKey(context), ledger.size(), record);
        return record.size();
    }

    /**
     * 按消息ID回查主记录
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @return 消息主记录VO，不存在时返回 null
     */
    @Override
    public MqMessageIncomeVO<R, T> get(IMqContext<R, T> context, String messageId) {
        if (StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] recorder.get skip, blank messageId, scope={}", scopeKey(context));
            return null;
        }
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(messageId);
        log.debug("[MQ-v2] recorder.get {}, scope={}, messageId={}, vo={}", vo == null ? "miss" : "hit",
            scopeKey(context), messageId, vo);
        return vo;
    }

    /**
     * 建档发送记录：同 messageId 重复建档保留首条
     *
     * @param record 发送记录，messageId 不为空
     */
    @Override
    public void recordSend(MqSendRecordVO<T> record) {
        if (record == null || StrUtil.isEmpty(record.getMessageId())) {
            log.warn("[MQ-v2] recorder.recordSend skip, blank messageId");
            return;
        }
        if (record.getStatus() == null) {
            record.setStatus(MqSendStatusEnum.PENDING);
        }
        LocalDateTime now = LocalDateTime.now();
        if (record.getCreateTime() == null) {
            record.setCreateTime(now);
        }
        if (record.getStatusTime() == null) {
            record.setStatusTime(now);
        }
        MqSendRecordVO<T> previous = sendRecords.putIfAbsent(record.getMessageId(), record);
        log.debug("[MQ-v2] recorder.recordSend {}, messageId={}, record={}",
            previous == null ? "created" : "duplicated", record.getMessageId(), record);
    }

    /**
     * 推进发送记录状态，SENT 时补记发送时间，异常时留异常摘要
     *
     * @param messageId 消息ID
     * @param status    目标状态
     * @param error     失败原因，成功时为 null
     */
    @Override
    public void updateSend(String messageId, MqSendStatusEnum status, Exception error) {
        if (StrUtil.isEmpty(messageId) || status == null) {
            log.debug("[MQ-v2] recorder.updateSend skip, blank messageId or status");
            return;
        }
        MqSendRecordVO<T> record = getSend(messageId);
        if (record == null) {
            log.debug("[MQ-v2] recorder.updateSend miss, messageId={}", messageId);
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        record.setStatus(status);
        record.setStatusTime(now);
        if (status == MqSendStatusEnum.SENT) {
            record.setSendTime(now);
        }
        if (error != null) {
            record.setErrorMessage(error.getMessage());
        }
        log.debug("[MQ-v2] recorder.updateSend to {}, messageId={}, retention={}, record={}", status, messageId,
            retentionOf(status), record);
    }

    /**
     * 按消息ID回查发送记录
     *
     * @param messageId 消息ID
     * @return 发送记录VO，不存在返回 null
     */
    @Override
    public MqSendRecordVO<T> getSend(String messageId) {
        if (StrUtil.isEmpty(messageId)) {
            return null;
        }
        MqSendRecordVO<T> record = sendRecords.get(messageId);
        if (record == null) {
            return null;
        }
        LocalDateTime baseline = record.getStatusTime() == null ? record.getCreateTime() : record.getStatusTime();
        if (baseline == null) {
            return record;
        }
        if (Duration.between(baseline, LocalDateTime.now()).compareTo(retentionOf(record.getStatus())) > 0) {
            log.debug("[MQ-v2] recorder.getSend expired, messageId={}, record={}", messageId, record);
            sendRecords.remove(messageId, record);
            return null;
        }
        log.debug("[MQ-v2] recorder.getSend hit, messageId={}, record={}", messageId, record);
        return record;
    }

    /**
     * 按状态取发送记录保留时长：关键状态 7 天，已完成 3 天
     *
     * @param status 发送状态
     * @return 保留时长
     */
    private Duration retentionOf(MqSendStatusEnum status) {
        return status == MqSendStatusEnum.SENT ? SEND_DONE_RETENTION : SEND_KEY_RETENTION;
    }

    /**
     * 取当前作用域键：以上下文ID隔离归属，空上下文归入 null 键
     *
     * @param context 当前上下文
     * @return 作用域键
     */
    private Long scopeKey(IMqContext<R, T> context) {
        Long id = context == null ? null : context.getContextId();
        return id == null ? NULL_SCOPE : id;
    }

    /**
     * 取得（惰性创建）当前上下文的主记录子表
     *
     * @param context 当前上下文
     * @return messageId → 主记录VO 的并发子表
     */
    private Map<String, MqMessageIncomeVO<R, T>> mainStoreOf(IMqContext<R, T> context) {
        return mainRecords.computeIfAbsent(scopeKey(context), k -> new ConcurrentHashMap<>());
    }

    /**
     * 取得（惰性创建）当前上下文的失败留痕子表
     *
     * @param context 当前上下文
     * @return messageId → 最近失败异常 的并发子表
     */
    private Map<String, Exception> errorStoreOf(IMqContext<R, T> context) {
        return errorStore.computeIfAbsent(scopeKey(context), k -> new ConcurrentHashMap<>());
    }
}
