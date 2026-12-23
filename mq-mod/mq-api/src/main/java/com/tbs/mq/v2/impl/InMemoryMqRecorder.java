package com.tbs.mq.v2.impl;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.mq.v2.core.IMqContext;
import com.tbs.mq.v2.core.IMqRecordSession;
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
import java.time.ZoneId;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 消息记录器的内存基本实现（v2 记录驱动模型 · 可靠性真源的进程内落地）
 * <p>
 * 以"上下文ID"为一级作用域隔离不同队列的归属，进程内维护两层记录，另按 messageId 单列发送记录：
 * <ul>
 *     <li>主记录：{@code contextId → (messageId → MqMessageVO)}，{@link #record} 建档（幂等：同 ID 重复建档
 *     保留首条并仍回成功）、处理会话内经 {@link IMqRecordSession#updateFlag} 推进状态与 {@link IMqRecordSession#errorFlag} 置 FAILED 并留痕异常、{@link #get} 回查；</li>
 *     <li>消费台账：{@code contextId → List<MqConsumeVO>}，处理会话内经 {@link IMqRecordSession#recordConsume} 追加每次分发的成/败行。</li>
 *     <li>发送记录：{@code messageId → MqSendRecordVO}，{@link #updateSend} 直接记录发送结果（不存在则新建、存在则覆盖最新结果）、
 *     {@link #getSend} 回查时按状态推进时间过滤：PENDING/SEND_FAILED 保留 7 天，SENT 保留 3 天，超期直接移除。</li>
 * </ul>
 * 记录会话：{@link #openSession} 返回内存会话，写入先在会话内暂存，commit 时统一生效，rollback 丢弃未提交写入并关闭会话；
 * 所有结构均为并发安全容器，适配接收线程与处理线程并发访问。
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
     * 主记录存储：上下文ID → (nodeId#messageId → 消息主记录VO)
     */
    private final Map<Long, Map<String, MqMessageIncomeVO<R, T>>> mainRecords = new ConcurrentHashMap<>();

    /**
     * 失败留痕：上下文ID → (nodeId#messageId → 最近一次失败异常)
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
        Date now = new Date();
        int created = 0;
        int duplicated = 0;
        for (MqMessageIncomeVO<R, T> vo : messages) {
            if (vo != null) {
                log.debug("[MQ-v2] recorder.record item, messageId={}, businessId={}, payloadType={}",
                    vo.getMessageId(), vo.getBusinessId(),
                    vo.getPayload() == null ? null : vo.getPayload().getClass().getName());
            }
            MqRecordVO<T> result = new MqRecordVO<>();
            if (vo == null || StrUtil.isEmpty(vo.getMessageId())) {
                result.setMessageId(vo == null ? null : vo.getMessageId());
                result.setSuccess(false);
                result.setException(new IllegalStateException("in-memory record requires a non-empty messageId"));
                results.add(result);
                log.debug("[MQ-v2] recorder.record reject blank messageId, scope={}", scopeKey(context));
                continue;
            }
            String recordKey = messageKey(context, vo.getMessageId());
            vo.setCreateTime(now);
            boolean isNew = store.putIfAbsent(recordKey, vo) == null;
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
     * 打开内存记录会话：写入暂存会话内，commit 统一生效，rollback 丢弃
     *
     * @param context 会话归属的消费上下文（队列级作用域）
     * @return 记录会话，不为空
     */
    @Override
    public IMqRecordSession<R, T> openSession(IMqContext<R, T> context) {
        return new InMemoryRecordSession(context);
    }

    /**
     * 推进主记录状态
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @param flag      目标状态
     */
    private void applyUpdateFlag(IMqContext<R, T> context, String messageId, MqMessageStatusEnum flag) {
        if (flag == null || StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] recorder.updateFlag skip, blank flag/messageId, scope={}, messageId={}",
                scopeKey(context), messageId);
            return;
        }
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(messageKey(context, messageId));
        if (vo != null) {
            vo.setFlag(flag.getCode());
            log.debug("[MQ-v2] recorder.updateFlag to {}, scope={}, messageId={}", flag, scopeKey(context), messageId);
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
    private void applyErrorFlag(IMqContext<R, T> context, String messageId, Exception e) {
        if (StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] recorder.errorFlag skip, blank messageId, scope={}", scopeKey(context));
            return;
        }
        String recordKey = messageKey(context, messageId);
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(recordKey);
        if (vo != null) {
            vo.setFlag(MqMessageStatusEnum.FAILED.getCode());
        }
        errorStoreOf(context).put(recordKey, e);
        log.debug("[MQ-v2] recorder.errorFlag to FAILED, scope={}, messageId={}, error={}", scopeKey(context), messageId,
            e == null ? null : e.getClass().getName());
    }

    /**
     * 批量追加消费台账行
     *
     * @param context 当前上下文
     * @param record  消费台账批次
     */
    private void applyRecordConsume(IMqContext<R, T> context, List<MqConsumeVO<T>> record) {
        if (CollUtil.isEmpty(record)) {
            log.debug("[MQ-v2] recorder.recordConsume skip empty ledger, scope={}", scopeKey(context));
            return;
        }
        List<MqConsumeVO<T>> ledger =
            consumeLedgers.computeIfAbsent(scopeKey(context), k -> new CopyOnWriteArrayList<>());
        Set<String> existing = new HashSet<>();
        for (MqConsumeVO<T> row : ledger) {
            if (row != null) {
                existing.add(consumeIdentity(row));
            }
        }
        List<MqConsumeVO<T>> fresh = new ArrayList<>();
        for (MqConsumeVO<T> row : record) {
            if (row != null && existing.add(consumeIdentity(row))) {
                fresh.add(row);
            }
        }
        ledger.addAll(fresh);
        log.debug("[MQ-v2] recorder.recordConsume append {} rows, scope={}, ledgerSize={}", fresh.size(),
            scopeKey(context), ledger.size());
    }

    /**
     * 构造台账三元业务身份键（contextId + nodeId + messageId）
     *
     * @param row 台账行
     * @return 身份键字符串
     */
    private String consumeIdentity(MqConsumeVO<T> row) {
        return (row.getContextId() == null ? "" : row.getContextId()) + "#"
            + (row.getNodeId() == null ? "" : row.getNodeId()) + "#" + row.getMessageId();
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
        MqMessageIncomeVO<R, T> vo = mainStoreOf(context).get(messageKey(context, messageId));
        log.debug("[MQ-v2] recorder.get {}, scope={}, messageId={}", vo == null ? "miss" : "hit", scopeKey(context),
            messageId);
        return vo;
    }

    /**
     * 记录一次发送结果：不存在时新建记录并写入结果，存在时覆盖为最新结果；SENT 补记发送时间，异常留摘要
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
        LocalDateTime now = LocalDateTime.now();
        MqSendRecordVO<T> record = sendRecords.get(messageId);
        if (record == null) {
            record = new MqSendRecordVO<>();
            record.setMessageId(messageId);
            record.setCreateTime(now);
            sendRecords.put(messageId, record);
        }
        record.setStatus(status);
        record.setStatusTime(now);
        if (status == MqSendStatusEnum.SENT) {
            record.setSendTime(now);
        }
        if (error != null) {
            record.setErrorMessage(error.getMessage());
        }
        log.debug("[MQ-v2] recorder.updateSend to {}, messageId={}, retention={}", status, messageId,
            retentionOf(status));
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
            log.debug("[MQ-v2] recorder.getSend expired, messageId={}", messageId);
            sendRecords.remove(messageId, record);
            return null;
        }
        log.debug("[MQ-v2] recorder.getSend hit, messageId={}", messageId);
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
     * 主记录内层键：nodeId#messageId（contextId 已由外层作用域隔离）
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @return 内层键
     */
    private String messageKey(IMqContext<R, T> context, String messageId) {
        String nodeId = context == null ? null : context.getNodeId();
        return (nodeId == null ? "" : nodeId) + "#" + messageId;
    }

    /**
     * 内存记录会话：写入先登记闭环操作，commit 时按登记顺序统一生效，rollback 丢弃未提交写入
     * <p>
     * 会话由处理线程独占持有，非线程安全。内存实现无跨语句失败点，commit 不会中途失败，故语义等价于内存事务。
     * </p>
     */
    private final class InMemoryRecordSession implements IMqRecordSession<R, T> {

        /**
         * 会话绑定的消费上下文（队列级作用域）
         */
        private final IMqContext<R, T> context;

        /**
         * 待提交的写入操作队列
         */
        private final List<Runnable> pending = new ArrayList<>();

        /**
         * 会话是否已关闭（提交成功/失败或回滚后置真）
         */
        private boolean closed;

        /**
         * 构造内存记录会话
         *
         * @param context 会话绑定的消费上下文
         */
        private InMemoryRecordSession(IMqContext<R, T> context) {
            this.context = context;
        }

        /**
         * 登记主记录状态推进，提交时生效
         *
         * @param messageId 消息ID
         * @param flag      目标状态
         */
        @Override
        public void updateFlag(String messageId, MqMessageStatusEnum flag) {
            assertOpen();
            pending.add(() -> applyUpdateFlag(context, messageId, flag));
        }

        /**
         * 登记失败留痕，提交时生效
         *
         * @param messageId 消息ID
         * @param e         失败原因异常
         */
        @Override
        public void errorFlag(String messageId, Exception e) {
            assertOpen();
            pending.add(() -> applyErrorFlag(context, messageId, e));
        }

        /**
         * 登记消费台账行，提交时落库
         *
         * @param record 消费台账批次
         * @return 本次登记的待落库行数
         */
        @Override
        public int recordConsume(List<MqConsumeVO<T>> record) {
            assertOpen();
            List<MqConsumeVO<T>> rows = new ArrayList<>();
            if (record != null) {
                record.stream().filter(row -> row != null).forEach(rows::add);
            }
            if (!rows.isEmpty()) {
                pending.add(() -> applyRecordConsume(context, rows));
            }
            return rows.size();
        }

        /**
         * 提交会话：按登记顺序统一生效并关闭会话；重复提交或提交已关闭会话抛断言异常
         */
        @Override
        public void commit() {
            assertOpen();
            closed = true;
            pending.forEach(Runnable::run);
            pending.clear();
        }

        /**
         * 回滚会话：丢弃未提交写入并关闭；已关闭会话调用无效果
         */
        @Override
        public void rollback() {
            if (closed) {
                return;
            }
            closed = true;
            pending.clear();
        }

        /**
         * 校验会话未关闭
         */
        private void assertOpen() {
            AssertUtil.isTrueSystemError(closed).i18n("mq.v2.record.session.closed").throwIt();
        }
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

    /**
     * 清理早于 availableTime 的过期记录：主记录、失败留痕、消费台账、发送记录四类一并清理。
     * <p>
     * 主记录仅清理终态（PROCESSED/FAILED），RECEIVED 未终态保留（与 Redis/DB 语义一致，避免丢消息）；
     * 主记录与 errorStore 内层键一致（nodeId#messageId），随主记录过期键同步删除失败留痕，避免孤儿；
     * 空子表/空列表同步移除，防止 contextId 维度持续膨胀。并发写入采用条件删除，避免误删新数据。
     * </p>
     *
     * @param availableTime 过期分界时间，为空时跳过
     */
    @Override
    public void clean(Date availableTime) {
        if (availableTime == null) {
            return;
        }
        int cleaned = 0;
        int processedCode = MqMessageStatusEnum.PROCESSED.getCode();
        int failedCode = MqMessageStatusEnum.FAILED.getCode();
        for (Map.Entry<Long, Map<String, MqMessageIncomeVO<R, T>>> scope : mainRecords.entrySet()) {
            Map<String, MqMessageIncomeVO<R, T>> main = scope.getValue();
            Map<String, Exception> errors = errorStore.get(scope.getKey());
            Iterator<Map.Entry<String, MqMessageIncomeVO<R, T>>> it = main.entrySet().iterator();
            while (it.hasNext()) {
                Map.Entry<String, MqMessageIncomeVO<R, T>> entry = it.next();
                MqMessageIncomeVO<R, T> vo = entry.getValue();
                Date createTime = vo == null ? null : vo.getCreateTime();
                boolean terminal = vo != null && vo.getFlag() != null
                    && (processedCode == vo.getFlag() || failedCode == vo.getFlag());
                if (terminal && createTime != null && createTime.before(availableTime)) {
                    it.remove();
                    if (errors != null) {
                        errors.remove(entry.getKey());
                    }
                    cleaned++;
                }
            }
            if (main.isEmpty()) {
                mainRecords.remove(scope.getKey(), main);
            }
            if (errors != null && errors.isEmpty()) {
                errorStore.remove(scope.getKey(), errors);
            }
        }
        for (Map.Entry<Long, List<MqConsumeVO<T>>> scope : consumeLedgers.entrySet()) {
            List<MqConsumeVO<T>> ledger = scope.getValue();
            ledger.removeIf(row -> {
                Date time = row == null ? null
                    : (row.getConsumeEndTime() == null ? row.getConsumeStartTime() : row.getConsumeEndTime());
                return time != null && time.before(availableTime);
            });
            if (ledger.isEmpty()) {
                consumeLedgers.remove(scope.getKey(), ledger);
            }
        }
        LocalDateTime threshold = availableTime.toInstant().atZone(ZoneId.systemDefault()).toLocalDateTime();
        sendRecords.entrySet().removeIf(entry -> {
            MqSendRecordVO<T> vo = entry.getValue();
            LocalDateTime time = vo == null ? null
                : (vo.getStatusTime() == null ? vo.getCreateTime() : vo.getStatusTime());
            return time != null && time.isBefore(threshold);
        });
        log.info("[MQ-v2] recorder.clean done, availableTime={}, cleanedMain={}", availableTime, cleaned);
    }
}
