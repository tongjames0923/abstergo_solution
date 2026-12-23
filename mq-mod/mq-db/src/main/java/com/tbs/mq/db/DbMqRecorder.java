package com.tbs.mq.db;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.function.EnumUtil;
import com.tbs.mq.db.entity.MqConsumeRecordEntity;
import com.tbs.mq.db.entity.MqMessageRecordEntity;
import com.tbs.mq.db.entity.MqSendRecordEntity;
import com.tbs.mq.db.mapper.MqConsumeRecordMapper;
import com.tbs.mq.db.mapper.MqMessageRecordMapper;
import com.tbs.mq.db.mapper.MqSendRecordMapper;
import com.tbs.mq.v2.core.IMqContext;
import com.tbs.mq.v2.core.IMqRecordSession;
import com.tbs.mq.v2.core.IMqRecorder;
import com.tbs.mq.v2.enums.MqMessageStatusEnum;
import com.tbs.mq.v2.enums.MqSendStatusEnum;
import com.tbs.mq.v2.vo.MqConsumeVO;
import com.tbs.mq.v2.vo.MqMessageIncomeVO;
import com.tbs.mq.v2.vo.MqRecordVO;
import com.tbs.mq.v2.vo.MqSendRecordVO;
import com.tbs.sql.service.QueryEngine;
import com.tbs.sql.util.TransactionUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;

import java.io.*;
import java.util.*;

/**
 * 消息记录器的数据库实现（v2 记录驱动模型 · 可靠性的持久化落地）
 * <p>
 * 以三张表承载与内存/Redis 实现同构的三层记录：
 * <ul>
 *     <li>消息主记录：{@code mq_message_record}（contextId + messageId 作用域），{@link #record} 批量建档
 *     （先按 contextId + messageId 判存实现幂等去重，缺席才插入）、{@link #get} 回查；</li>
 *     <li>消费台账：{@code mq_consume_record}，记录会话内批量追加每次分发的成/败行；</li>
 *     <li>发送记录：{@code mq_send_record}（按全局 messageId 寻址）为 insert-only 流水表，只记录 messageId + 结果状态，
 *     不保存发送内容与路由元信息；写路径走本地缓冲（满批触发批量插入，周期刷库由外部调度组件触发，批写失败降级逐条），
 *     {@link #updateSend} 追加一条发送结果流水、{@link #getSend} 优先读缓冲再按主键倒序取最新流水；
 *     发送记录仅作生产端留痕（核心可靠性在消费侧），进程崩溃可能丢失尚未刷出的发送记录。</li>
 * </ul>
 * 记录会话：{@link #openSession} 返回的会话把写入登记为待提交操作，{@link IMqRecordSession#commit()} 内通过
 * {@link TransactionUtil} 开启一个 Spring 本地事务一次性提交全部登记操作（台账落库 + 状态推进原子生效），
 * 提交失败由 Spring 回滚；{@link IMqRecordSession#rollback()} 丢弃未提交操作并关闭会话。
 * </p>
 * <p>
 * 落库约定：
 * <ul>
 *     <li>消费主记录的业务负载与消息头（即“收到什么”）以 JDK 序列化后 Base64 编码存入文本列，
 *     厂商原始消息（rawMessage）不落库；发送记录只留 messageId 与结果状态；</li>
 *     <li>异常统一转为字符串摘要（类名 + 消息 + 有限层 cause + 首帧栈），不序列化异常对象；</li>
 *     <li>不设唯一索引，主记录建档判存采用业务层判重（写入前查询 + 批量插入）；发送记录为追加式流水不做判重，
 *     同 messageId 可有多条结果记录，回查统一按主键/创建时间倒序取首行（遵循 03 分册 3.3.3 的已知代价约定）；</li>
 *     <li>清理由 {@link #clean(Date)} 触发（外部定时调度）：主记录清终态过期行、台账清过期行、发送流水整表删除；
 *     未终态主记录保留，避免丢消息。</li>
 * </ul>
 * </p>
 *
 * @param <R> 厂商原始消息类型（传输层）
 * @param <T> 业务负载类型
 * @author tongj
 * @since 2.0.0
 */
@Slf4j
public class DbMqRecorder<R, T extends Serializable> implements IMqRecorder<R, T> {

    /**
     * 记录器ID：DB 实现占用 10003（内存 10001、Redis 10002）
     */
    public static final Long RECORDER_ID = 10003L;

    /**
     * 缺省作用域：上下文未提供上下文ID时归入此桶，避免查询条件为空
     */
    private static final Long NULL_SCOPE = 0L;

    /**
     * 建档判存 IN 查询分批大小：避免触发 Oracle IN 列表上限
     */
    private static final int IN_QUERY_BATCH = 500;

    /**
     * 异常摘要最大长度
     */
    private static final int EXCEPTION_SUMMARY_MAX_LENGTH = 2048;

    /**
     * 发送记录缓冲批量阈值：缓冲量达到该值立即触发刷库
     */
    private static final int SEND_BUFFER_BATCH_SIZE = 500;

    /**
     * 发送记录缓冲锁：保护待插入记录与待更新状态
     */
    private final Object sendBufferLock = new Object();

    /**
     * 发送记录刷库锁：串行化批量插入与状态更新，保证刷库顺序
     */
    private final Object sendFlushLock = new Object();

    /**
     * 发送记录缓冲：暂存待批量插入的发送结果流水实体
     */
    private final List<MqSendRecordEntity> sendBuffer = new ArrayList<>();

    /**
     * 消息主记录 Mapper
     */
    @Resource
    private MqMessageRecordMapper messageRecordMapper;

    /**
     * 消费台账 Mapper
     */
    @Resource
    private MqConsumeRecordMapper consumeRecordMapper;

    /**
     * 发送记录 Mapper
     */
    @Resource
    private MqSendRecordMapper sendRecordMapper;

    /**
     * 编程式事务工具：把记录会话登记的写入纳入同一个 Spring 本地事务
     */
    @Resource
    private TransactionUtil transactionUtil;

    /**
     * 获取记录器ID
     *
     * @return 记录器ID
     */
    @Override
    public Long getRecorderId() {
        return RECORDER_ID;
    }

    /**
     * 批量建档：按 contextId + nodeId + messageId 三元判存实现幂等去重，缺席项在一个事务内批量插入，逐条返回建档结果
     *
     * @param context  建档归属的消费上下文（队列级作用域）
     * @param messages 待建档的消息VO批次
     * @return 与入参逐条配对（按 messageId）的建档结果列表
     */
    @Override
    public List<MqRecordVO<T>> record(IMqContext<R, T> context, List<MqMessageIncomeVO<R, T>> messages) {
        List<MqRecordVO<T>> results = new ArrayList<>();
        if (CollUtil.isEmpty(messages)) {
            log.debug("[MQ-v2] db recorder.record skip empty batch, contextId={}", scopeKey(context));
            return results;
        }
        Long contextId = scopeKey(context);
        String nodeId = context.getNodeId();
        Map<String, MqMessageIncomeVO<R, T>> uniqueMessages = new LinkedHashMap<>();
        for (MqMessageIncomeVO<R, T> vo : messages) {
            MqRecordVO<T> result = new MqRecordVO<>();
            if (vo == null || StrUtil.isEmpty(vo.getMessageId())) {
                result.setMessageId(vo == null ? null : vo.getMessageId());
                result.setSuccess(false);
                result.setException(new IllegalStateException(I18nUtil.get("mq.v2.record.message.id.required")));
                results.add(result);
                log.debug("[MQ-v2] db recorder.record reject blank messageId, contextId={}", contextId);
                continue;
            }
            result.setMessageId(vo.getMessageId());
            result.setBody(vo.getPayload());
            result.setSuccess(true);
            results.add(result);
            uniqueMessages.putIfAbsent(vo.getMessageId(), vo);
        }
        if (uniqueMessages.isEmpty()) {
            return results;
        }
        Map<String, Exception> failed = new HashMap<>();
        try {
            Set<String> existing = queryExistingMessageIds(contextId, nodeId, uniqueMessages.keySet());
            List<MqMessageRecordEntity> toInsert = new ArrayList<>();
            Date now = new Date();
            for (Map.Entry<String, MqMessageIncomeVO<R, T>> entry : uniqueMessages.entrySet()) {
                if (existing.contains(entry.getKey())) {
                    continue;
                }
                try {
                    toInsert.add(toMessageEntity(contextId, nodeId, entry.getValue(), now));
                } catch (Exception e) {
                    failed.put(entry.getKey(), e);
                }
            }
            if (!toInsert.isEmpty()) {
                try {
                    transactionUtil.executeTransaction(() -> messageRecordMapper.insertList(toInsert));
                } catch (Exception e) {
                    log.error("[MQ-v2] db recorder.record insert failed, contextId={}, size={}", contextId,
                        toInsert.size(), e);
                    for (MqMessageRecordEntity entity : toInsert) {
                        failed.put(entity.getMessageId(), e);
                    }
                }
            }
            log.debug("[MQ-v2] db recorder.record done, contextId={}, total={}, unique={}, existing={}, failed={}",
                contextId, messages.size(), uniqueMessages.size(), existing.size(), failed.size());
        } catch (Exception e) {
            log.error("[MQ-v2] db recorder.record query existing failed, contextId={}", contextId, e);
            for (String messageId : uniqueMessages.keySet()) {
                failed.putIfAbsent(messageId, e);
            }
        }
        if (!failed.isEmpty()) {
            for (MqRecordVO<T> result : results) {
                Exception error = result.getMessageId() == null ? null : failed.get(result.getMessageId());
                if (error != null) {
                    result.setSuccess(false);
                    result.setException(error);
                }
            }
        }
        return results;
    }

    /**
     * 打开数据库记录会话：写入先登记，commit 时在一个 Spring 本地事务内统一落库，rollback 丢弃
     *
     * @param context 会话归属的消费上下文（队列级作用域）
     * @return 记录会话，不为空
     */
    @Override
    public IMqRecordSession<R, T> openSession(IMqContext<R, T> context) {
        return new DbRecordSession(context);
    }

    /**
     * 按消息ID回查主记录
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @return 消息主记录VO（rawMessage 不落库，恒为空），不存在时返回 null
     */
    @Override
    public MqMessageIncomeVO<R, T> get(IMqContext<R, T> context, String messageId) {
        if (StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] db recorder.get skip, blank messageId, contextId={}", scopeKey(context));
            return null;
        }
        Long contextId = scopeKey(context);
        String nodeId = context.getNodeId();
        MqMessageRecordEntity record = findMessageRecord(contextId, nodeId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.get miss, contextId={}, nodeId={}, messageId={}", contextId, nodeId,
                messageId);
            return null;
        }
        T payload = decodeObject(record.getPayload(), "payload");
        Map<String, String> headers = decodeObject(record.getHeaders(), Map.class.getName());
        MqMessageIncomeVO<R, T> vo = MqMessageIncomeVO.<R, T>builder().messageId(record.getMessageId())
            .nodeId(record.getNodeId()).businessId(record.getBusinessId()).payload(payload).headers(headers)
            .flag(record.getFlag()).build();
        log.debug("[MQ-v2] db recorder.get hit, contextId={}, nodeId={}, messageId={}", contextId, nodeId, messageId);
        return vo;
    }

    /**
     * 记录一次发送结果：append-only 发送流水写入本地缓冲，满批/定时触发批量落库
     * <p>
     * 投递前不再预建档，每次投递结果（SENT/SEND_FAILED）追加一行；同 messageId 可有多条流水，回查取最新。
     * 热路径不访问数据库；发送记录仅作生产端留痕（核心可靠性在消费侧），进程崩溃可能丢失尚未刷出的缓冲记录。
     * </p>
     *
     * @param messageId 消息ID
     * @param status    目标状态
     * @param error     失败原因，成功时为 null（发送表只留结果状态，不留失败摘要）
     */
    @Override
    public void updateSend(String messageId, MqSendStatusEnum status, Exception error) {
        if (StrUtil.isEmpty(messageId) || status == null) {
            log.debug("[MQ-v2] db recorder.updateSend skip, blank messageId or status");
            return;
        }
        MqSendRecordEntity entity = toSendEntity(messageId, status);
        boolean flushNeeded;
        synchronized (sendBufferLock) {
            sendBuffer.add(entity);
            flushNeeded = sendBuffer.size() >= SEND_BUFFER_BATCH_SIZE;
            log.debug("[MQ-v2] db recorder.updateSend buffered, messageId={}, status={}, bufferSize={}", messageId,
                status, sendBuffer.size());
        }
        if (flushNeeded) {
            flushSendBuffer();
        }
    }

    /**
     * 按消息ID回查最近一次发送结果：优先从缓冲倒序查找最新流水，缓冲未命中再按主键倒序回查库
     *
     * @param messageId 消息ID
     * @return 发送记录VO（仅 messageId + 状态），不存在返回 null
     */
    @Override
    public MqSendRecordVO<T> getSend(String messageId) {
        if (StrUtil.isEmpty(messageId)) {
            return null;
        }
        synchronized (sendBufferLock) {
            for (int i = sendBuffer.size() - 1; i >= 0; i--) {
                MqSendRecordEntity buffered = sendBuffer.get(i);
                if (messageId.equals(buffered.getMessageId())) {
                    MqSendRecordVO<T> record = toSendVO(buffered);
                    log.debug("[MQ-v2] db recorder.getSend hit buffer, messageId={}, status={}", messageId,
                        record.getStatus());
                    return record;
                }
            }
        }
        MqSendRecordEntity entity = findSendRecord(messageId);
        if (entity == null) {
            log.debug("[MQ-v2] db recorder.getSend miss, messageId={}", messageId);
            return null;
        }
        MqSendRecordVO<T> record = toSendVO(entity);
        log.debug("[MQ-v2] db recorder.getSend hit, messageId={}, status={}", messageId, record.getStatus());
        return record;
    }

    /**
     * 刷新发送记录缓冲：批量插入新流水（insert-only，无更新路径）；由满批触发或外部调度组件调用
     */
    public void flushSendBuffer() {
        try {
            synchronized (sendFlushLock) {
                List<MqSendRecordEntity> newRecords;
                synchronized (sendBufferLock) {
                    if (sendBuffer.isEmpty()) {
                        log.debug("[MQ-v2] db recorder flush send skip, buffer empty");
                        return;
                    }
                    newRecords = new ArrayList<>(sendBuffer);
                    sendBuffer.clear();
                }
                writeSendRecords(newRecords);
                log.debug("[MQ-v2] db recorder flush send done, newRecords={}", newRecords.size());
            }
        } catch (Exception e) {
            log.error("[MQ-v2] db recorder flush send buffer error", e);
        }
    }

    /**
     * 批量写入发送记录；批写失败降级为逐条写入
     * <p>
     * 本方法刻意不加事务：发送记录仅作生产端留痕（核心可靠性在消费侧），{@code insertList} 按方言上限分批执行、
     * 不构成原子操作；整批包事务会因单条脏数据回滚已成功批次，放大失败半径，故保留尽力写入语义
     * （见 03 分册 3.3.2 第 2 条例外口径）。
     * </p>
     *
     * @param batch 待写入发送记录实体批次
     */
    private void writeSendRecords(List<MqSendRecordEntity> batch) {
        try {
            sendRecordMapper.insertList(batch);
            log.debug("[MQ-v2] db recorder flush send batch inserted, size={}", batch.size());
        } catch (Exception e) {
            log.error("[MQ-v2] db recorder flush send batch failed, fallback per record, size={}", batch.size(), e);
            for (MqSendRecordEntity entity : batch) {
                try {
                    sendRecordMapper.insertSelective(entity);
                } catch (Exception ex) {
                    log.error("[MQ-v2] db recorder flush send record failed, messageId={}", entity.getMessageId(), ex);
                }
            }
        }
    }

    /**
     * 推进主记录状态（会话提交时生效）
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @param flag      目标状态
     */
    private void applyUpdateFlag(IMqContext<R, T> context, String messageId, MqMessageStatusEnum flag) {
        if (flag == null || StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] db recorder.updateFlag skip, blank flag/messageId, contextId={}, messageId={}",
                scopeKey(context), messageId);
            return;
        }
        Long contextId = scopeKey(context);
        String nodeId = context.getNodeId();
        MqMessageRecordEntity record = findMessageRecord(contextId, nodeId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.updateFlag miss, contextId={}, nodeId={}, messageId={}", contextId, nodeId,
                messageId);
            return;
        }
        MqMessageRecordEntity update = new MqMessageRecordEntity();
        update.setId(record.getId());
        update.setFlag(flag.getCode());
        update.setUpdateTime(new Date());
        int affected = messageRecordMapper.updateByPrimaryKeySelective(update);
        log.debug("[MQ-v2] db recorder.updateFlag to {}, contextId={}, nodeId={}, messageId={}, affected={}", flag,
            contextId, nodeId, messageId, affected);
    }

    /**
     * 置主记录为 FAILED 并留失败原因摘要（会话提交时生效）
     *
     * @param context   当前上下文
     * @param messageId 消息ID
     * @param e         失败原因异常
     */
    private void applyErrorFlag(IMqContext<R, T> context, String messageId, Exception e) {
        if (StrUtil.isEmpty(messageId)) {
            log.debug("[MQ-v2] db recorder.errorFlag skip, blank messageId, contextId={}", scopeKey(context));
            return;
        }
        Long contextId = scopeKey(context);
        String nodeId = context.getNodeId();
        MqMessageRecordEntity record = findMessageRecord(contextId, nodeId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.errorFlag miss, contextId={}, nodeId={}, messageId={}", contextId, nodeId,
                messageId);
            return;
        }
        MqMessageRecordEntity update = new MqMessageRecordEntity();
        update.setId(record.getId());
        update.setFlag(MqMessageStatusEnum.FAILED.getCode());
        update.setErrorMessage(summarizeException(e));
        update.setUpdateTime(new Date());
        int affected = messageRecordMapper.updateByPrimaryKeySelective(update);
        log.debug("[MQ-v2] db recorder.errorFlag to FAILED, contextId={}, nodeId={}, messageId={}, affected={}, error={}",
            contextId, nodeId, messageId, affected, e == null ? null : e.getClass().getName());
    }

    /**
     * 批量追加消费台账行（会话提交时生效，异常对象转字符串摘要）
     *
     * @param context 当前上下文
     * @param record  消费台账批次
     * @return 本次登记的待落库行数
     */
    private int applyRecordConsume(IMqContext<R, T> context, List<MqConsumeVO<T>> record) {
        if (CollUtil.isEmpty(record)) {
            log.debug("[MQ-v2] db recorder.recordConsume skip empty ledger, contextId={}", scopeKey(context));
            return 0;
        }
        Long contextId = scopeKey(context);
        Set<String> messageIds = new HashSet<>();
        String nodeId = null;
        Long ledgerContextId = null;
        for (MqConsumeVO<T> row : record) {
            if (row == null) {
                continue;
            }
            messageIds.add(row.getMessageId());
            if (nodeId == null) {
                nodeId = row.getNodeId();
            }
            if (ledgerContextId == null) {
                ledgerContextId = row.getContextId();
            }
        }
        if (ledgerContextId == null) {
            ledgerContextId = contextId;
        }
        Set<String> existing = queryExistingConsumeMessages(ledgerContextId, nodeId, messageIds);
        List<MqConsumeRecordEntity> entities = new ArrayList<>(record.size());
        for (MqConsumeVO<T> row : record) {
            if (row != null && !existing.contains(row.getMessageId())) {
                entities.add(toConsumeEntity(contextId, row));
            }
        }
        if (entities.isEmpty()) {
            log.debug("[MQ-v2] db recorder.recordConsume skip existing ledger, contextId={}, nodeId={}, messageIds={}",
                contextId, nodeId, messageIds);
            return 0;
        }
        consumeRecordMapper.insertList(entities);
        log.debug("[MQ-v2] db recorder.recordConsume append {} rows, contextId={}, nodeId={}", entities.size(), contextId,
            nodeId);
        return entities.size();
    }

    /**
     * 按 contextId + nodeId + messageId 查询主记录（重复行场景按创建时间、主键倒序取首行）
     *
     * @param contextId 上下文作用域
     * @param nodeId    节点ID
     * @param messageId 消息ID
     * @return 主记录实体，不存在返回 null
     */
    private MqMessageRecordEntity findMessageRecord(Long contextId, String nodeId, String messageId) {
        var builder = QueryEngine.getEntityQueryWrapper(MqMessageRecordEntity.class).query()
            .where()
            .equal(MqMessageRecordEntity::getContextId, contextId)
            .equal(MqMessageRecordEntity::getNodeId, nodeId)
            .equal(MqMessageRecordEntity::getMessageId, messageId)
            .pour();
        builder.getOrderSupport().ifPresent(order -> {
            order.orderByDesc(MqMessageRecordEntity::getCreateTime);
            order.orderByDesc(MqMessageRecordEntity::getId);
        });
        return builder.fetchOne();
    }

    /**
     * 批量查询已存在的消息ID（三元业务身份键建档判存，按 IN 上限分批）
     *
     * @param contextId  上下文作用域
     * @param nodeId     节点ID
     * @param messageIds 待判存的消息ID集合
     * @return 已存在的消息ID集合
     */
    private Set<String> queryExistingMessageIds(Long contextId, String nodeId, Set<String> messageIds) {
        Set<String> existing = new HashSet<>();
        if (CollUtil.isEmpty(messageIds)) {
            return existing;
        }
        List<String> ids = new ArrayList<>(messageIds);
        for (int from = 0; from < ids.size(); from += IN_QUERY_BATCH) {
            List<String> batch = ids.subList(from, Math.min(from + IN_QUERY_BATCH, ids.size()));
            var builder = QueryEngine.getEntityQueryWrapper(MqMessageRecordEntity.class).query()
                .where()
                .equal(MqMessageRecordEntity::getContextId, contextId)
                .equal(MqMessageRecordEntity::getNodeId, nodeId)
                .in(MqMessageRecordEntity::getMessageId, batch)
                .pour();
            List<MqMessageRecordEntity> rows = builder.fetch();
            if (rows != null) {
                for (MqMessageRecordEntity row : rows) {
                    existing.add(row.getMessageId());
                }
            }
        }
        return existing;
    }

    /**
     * 批量查询已存在的消费台账消息ID（三元业务身份键判存，按 IN 上限分批）
     *
     * @param contextId  上下文作用域
     * @param nodeId     节点ID
     * @param messageIds 待判存的消息ID集合
     * @return 已存在台账行的消息ID集合
     */
    private Set<String> queryExistingConsumeMessages(Long contextId, String nodeId, Set<String> messageIds) {
        Set<String> existing = new HashSet<>();
        if (CollUtil.isEmpty(messageIds)) {
            return existing;
        }
        List<String> ids = new ArrayList<>(messageIds);
        for (int from = 0; from < ids.size(); from += IN_QUERY_BATCH) {
            List<String> batch = ids.subList(from, Math.min(from + IN_QUERY_BATCH, ids.size()));
            var builder = QueryEngine.getEntityQueryWrapper(MqConsumeRecordEntity.class).query()
                .where()
                .equal(MqConsumeRecordEntity::getContextId, contextId)
                .equal(MqConsumeRecordEntity::getNodeId, nodeId)
                .in(MqConsumeRecordEntity::getMessageId, batch)
                .pour();
            List<MqConsumeRecordEntity> rows = builder.fetch();
            if (rows != null) {
                for (MqConsumeRecordEntity row : rows) {
                    existing.add(row.getMessageId());
                }
            }
        }
        return existing;
    }

    /**
     * 按 messageId 查询发送记录（重复行场景按主键倒序取首行）
     *
     * @param messageId 消息ID
     * @return 发送记录实体，不存在返回 null
     */
    private MqSendRecordEntity findSendRecord(String messageId) {
        var builder = QueryEngine.getEntityQueryWrapper(MqSendRecordEntity.class).query()
            .where()
            .equal(MqSendRecordEntity::getMessageId, messageId)
            .pour();
        builder.getOrderSupport().ifPresent(order -> order.orderByDesc(MqSendRecordEntity::getId));
        return builder.fetchOne();
    }

    /**
     * 主记录VO转实体（payload/headers 序列化后落库）
     *
     * @param contextId 上下文作用域
     * @param nodeId    节点ID
     * @param vo        消息主记录VO
     * @param now       建档时间
     * @return 主记录实体
     */
    private MqMessageRecordEntity toMessageEntity(Long contextId, String nodeId, MqMessageIncomeVO<R, T> vo, Date now) {
        MqMessageRecordEntity entity = new MqMessageRecordEntity();
        entity.setContextId(contextId);
        entity.setNodeId(nodeId);
        entity.setMessageId(vo.getMessageId());
        entity.setBusinessId(vo.getBusinessId());
        entity.setPayload(encodeObject(vo.getPayload(),
            vo.getPayload() == null ? null : vo.getPayload().getClass().getName()));
        entity.setHeaders(encodeObject(vo.getHeaders(), Map.class.getName()));
        entity.setFlag(vo.getFlag() == null ? MqMessageStatusEnum.RECEIVED.getCode() : vo.getFlag());
        entity.setCreateTime(now);
        entity.setUpdateTime(now);
        return entity;
    }

    /**
     * 消费台账VO转实体（异常对象转摘要字符串）
     *
     * @param contextId 上下文作用域
     * @param row       消费台账行
     * @return 消费台账实体
     */
    private MqConsumeRecordEntity toConsumeEntity(Long contextId, MqConsumeVO<T> row) {
        MqConsumeRecordEntity entity = new MqConsumeRecordEntity();
        entity.setContextId(row.getContextId() == null ? contextId : row.getContextId());
        entity.setNodeId(row.getNodeId());
        entity.setMessageId(row.getMessageId());
        entity.setConsumeId(row.getConsumeId());
        entity.setBusinessId(row.getBusinessId());
        entity.setConsumeStartTime(row.getConsumeStartTime());
        entity.setConsumeEndTime(row.getConsumeEndTime());
        entity.setFlag(row.getFlag());
        entity.setErrorMessage(summarizeException(row.getException()));
        return entity;
    }

    /**
     * 构造发送结果流水实体（只落 messageId 与结果状态）
     *
     * @param messageId 消息ID
     * @param status    目标状态
     * @return 发送记录实体
     */
    private MqSendRecordEntity toSendEntity(String messageId, MqSendStatusEnum status) {
        MqSendRecordEntity entity = new MqSendRecordEntity();
        entity.setMessageId(messageId);
        entity.setStatus(status.getCode());
        return entity;
    }

    /**
     * 发送记录实体转VO（只还原 messageId 与结果状态，其余字段不落库恒为空）
     *
     * @param entity 发送记录实体
     * @return 发送记录VO
     */
    private MqSendRecordVO<T> toSendVO(MqSendRecordEntity entity) {
        MqSendStatusEnum status = entity.getStatus() == null ? null
            : EnumUtil.valueOf(MqSendStatusEnum.class, entity.getStatus());
        return MqSendRecordVO.<T>builder().messageId(entity.getMessageId()).status(status).build();
    }

    /**
     * 对象序列化为 Base64 文本（JDK 序列化）
     *
     * @param value    待序列化对象，可为空
     * @param typeName 类型名，用于序列化失败提示
     * @return Base64 文本，空对象返回 null
     */
    private String encodeObject(Object value, String typeName) {
        if (value == null) {
            return null;
        }
        try (ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ObjectOutputStream out = new ObjectOutputStream(bytes)) {
            out.writeObject(value);
            out.flush();
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Exception e) {
            AssertUtil.isTrueSystemError(true).i18n("mq.v2.payload.serialize.failed").params(typeName).throwIt();
            return null;
        }
    }

    /**
     * Base64 文本反序列化为对象（JDK 反序列化）
     *
     * @param encoded  Base64 文本，可为空
     * @param typeName 类型名，用于反序列化失败提示
     * @param <V>      目标类型
     * @return 反序列化对象，空文本返回 null
     */
    @SuppressWarnings("unchecked")
    private <V> V decodeObject(String encoded, String typeName) {
        if (StrUtil.isEmpty(encoded)) {
            return null;
        }
        try (InputStream bytes = new ByteArrayInputStream(Base64.getDecoder().decode(encoded));
            ObjectInputStream in = new ObjectInputStream(bytes)) {
            return (V)in.readObject();
        } catch (Exception e) {
            AssertUtil.isTrueSystemError(true).i18n("mq.v2.payload.deserialize.failed").params(typeName).throwIt();
            return null;
        }
    }

    /**
     * 异常转字符串摘要：类名 + 消息 + 有限层 cause + 栈顶帧，并截断到上限长度
     *
     * @param error 异常对象，可为空
     * @return 摘要字符串，空异常返回 null
     */
    private String summarizeException(Throwable error) {
        if (error == null) {
            return null;
        }
        StringBuilder summary = new StringBuilder(error.getClass().getName());
        if (StrUtil.isNotEmpty(error.getMessage())) {
            summary.append(": ").append(error.getMessage());
        }
        Throwable cause = error.getCause();
        int depth = 0;
        while (cause != null && depth < 3) {
            summary.append(" <- ").append(cause.getClass().getName());
            if (StrUtil.isNotEmpty(cause.getMessage())) {
                summary.append(": ").append(cause.getMessage());
            }
            cause = cause.getCause();
            depth++;
        }
        StackTraceElement[] trace = error.getStackTrace();
        if (trace != null && trace.length > 0) {
            summary.append(" @ ").append(trace[0]);
        }
        String text = summary.toString();
        if (text.length() > EXCEPTION_SUMMARY_MAX_LENGTH) {
            return text.substring(0, EXCEPTION_SUMMARY_MAX_LENGTH);
        }
        return text;
    }

    /**
     * 取当前作用域键：以上下文ID隔离归属，空上下文归入 0
     *
     * @param context 当前上下文
     * @return 作用域键
     */
    private Long scopeKey(IMqContext<R, T> context) {
        Long id = context == null ? null : context.getContextId();
        return id == null ? NULL_SCOPE : id;
    }

    /**
     * 数据库记录会话：登记待提交操作，commit 时在一个 Spring 本地事务内统一提交
     * <p>
     * 会话由处理线程独占持有，非线程安全。commit 内由 {@link TransactionUtil} 负责事务开启、提交与失败回滚；
     * commit 之后会话关闭，rollback 仅丢弃未提交操作并关闭会话。
     * </p>
     */
    private final class DbRecordSession implements IMqRecordSession<R, T> {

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
         * 构造数据库记录会话
         *
         * @param context 会话绑定的消费上下文
         */
        private DbRecordSession(IMqContext<R, T> context) {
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
         * 提交会话：在一个 Spring 本地事务内按登记顺序执行全部操作并关闭会话；中途失败由事务回滚
         */
        @Override
        public void commit() {
            assertOpen();
            closed = true;
            if (pending.isEmpty()) {
                return;
            }
            try {
                transactionUtil.executeTransaction(() -> pending.forEach(Runnable::run));
                log.debug("[MQ-v2] db recorder session commit, contextId={}, operations={}", scopeKey(context),
                    pending.size());
            } finally {
                pending.clear();
            }
        }

        /**
         * 回滚会话：丢弃未提交操作并关闭；已关闭会话调用无效果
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
     * 清理过期记录（三表原子清理）：
     * <ul>
     *     <li>主记录：仅删终态（PROCESSED/FAILED）且 update_time 早于 availableTime，RECEIVED 未终态保留；</li>
     *     <li>消费台账：删 consume_end_time 早于 availableTime 的行；</li>
     *     <li>发送流水：整表删除（该表只留 messageId + 状态、无时间列，仅作生产端留痕）。</li>
     * </ul>
     * 按条件查主键后经 {@code deleteByIdList} 分批删除（复用方言上限分批，避免手写范围删除 SQL）。
     * <p>
     * ponytail: 发送流水表无时间列，全量查主键再分批删；若该表数据量增长到影响内存，
     * 升级路径为给表加 create_time 列改按时间清理，或由运维执行 TRUNCATE。
     * </p>
     *
     * @param availableTime 过期分界时间，为空时跳过
     */
    @Override
    public void clean(Date availableTime) {
        if (availableTime == null) {
            return;
        }
        transactionUtil.executeTransaction(() -> {
            List<Long> messageIds = QueryEngine.getEntityQueryWrapper(MqMessageRecordEntity.class).query()
                .where()
                .in(MqMessageRecordEntity::getFlag,
                    List.of(MqMessageStatusEnum.PROCESSED.getCode(), MqMessageStatusEnum.FAILED.getCode()))
                .lessThan(MqMessageRecordEntity::getUpdateTime, availableTime)
                .pour().fetch().stream().map(MqMessageRecordEntity::getId).toList();
            int deletedMessage = messageRecordMapper.deleteByIdList(messageIds);

            List<Long> consumeIds = QueryEngine.getEntityQueryWrapper(MqConsumeRecordEntity.class).query()
                .where().lessThan(MqConsumeRecordEntity::getConsumeEndTime, availableTime)
                .pour().fetch().stream().map(MqConsumeRecordEntity::getId).toList();
            int deletedConsume = consumeRecordMapper.deleteByIdList(consumeIds);

            List<Long> sendIds = QueryEngine.getEntityQueryWrapper(MqSendRecordEntity.class).query()
                .pour().fetch().stream().map(MqSendRecordEntity::getId).toList();
            int deletedSend = sendRecordMapper.deleteByIdList(sendIds);

            log.info("[MQ-v2] db recorder.clean done, availableTime={}, deletedMessage={}, deletedConsume={}, deletedSend={}",
                availableTime, deletedMessage, deletedConsume, deletedSend);
        });
    }

}
