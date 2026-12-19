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
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.*;

/**
 * 消息记录器的数据库实现（v2 记录驱动模型 · 可靠性的持久化落地）
 * <p>
 * 以三张表承载与内存/Redis 实现同构的三层记录：
 * <ul>
 *     <li>消息主记录：{@code mq_message_record}（contextId + messageId 作用域），{@link #record} 批量建档
 *     （先按 contextId + messageId 判存实现幂等去重，缺席才插入）、{@link #get} 回查；</li>
 *     <li>消费台账：{@code mq_consume_record}，记录会话内批量追加每次分发的成/败行；</li>
 *     <li>发送记录：{@code mq_send_record}（按全局 messageId 寻址），{@link #recordSend} 判存建档、
 *     {@link #updateSend} 推进状态、{@link #getSend} 回查；发送记录当前仅留痕，无补发与扫描枚举能力。</li>
 * </ul>
 * 记录会话：{@link #openSession} 返回的会话把写入登记为待提交操作，{@link IMqRecordSession#commit()} 内通过
 * {@link TransactionUtil} 开启一个 Spring 本地事务一次性提交全部登记操作（台账落库 + 状态推进原子生效），
 * 提交失败由 Spring 回滚；{@link IMqRecordSession#rollback()} 丢弃未提交操作并关闭会话。
 * </p>
 * <p>
 * 落库约定：
 * <ul>
 *     <li>业务负载与消息头以 JDK 序列化后 Base64 编码存入文本列，厂商原始消息（rawMessage）不落库；</li>
 *     <li>异常统一转为字符串摘要（类名 + 消息 + 有限层 cause + 首帧栈），不序列化异常对象；</li>
 *     <li>不设唯一索引，建档判存采用“写入前查询 + 批量插入”的业务层判重方式，并发下极端场景可能产生重复行，
 *     回查统一按创建时间倒序取首行（遵循 03 分册 3.3.3 的已知代价约定）；</li>
 *     <li>记录不做归档与物理清理：主记录保留终态行，发送记录按状态在 {@link #getSend} 读取时做保留期过滤，
 *     物理清理交由后续运维脚本/定时组件。</li>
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
     * 关键发送记录保留时长：PENDING / SEND_FAILED
     */
    private static final Duration SEND_KEY_RETENTION = Duration.ofDays(7);

    /**
     * 已完成发送记录保留时长：SENT
     */
    private static final Duration SEND_DONE_RETENTION = Duration.ofDays(3);

    /**
     * 异常摘要最大长度
     */
    private static final int EXCEPTION_SUMMARY_MAX_LENGTH = 2048;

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
     * 批量建档：按 contextId + messageId 判存实现幂等去重，缺席项在一个事务内批量插入，逐条返回建档结果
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
            Set<String> existing = queryExistingMessageIds(contextId, uniqueMessages.keySet());
            List<MqMessageRecordEntity> toInsert = new ArrayList<>();
            Date now = new Date();
            for (Map.Entry<String, MqMessageIncomeVO<R, T>> entry : uniqueMessages.entrySet()) {
                if (existing.contains(entry.getKey())) {
                    continue;
                }
                try {
                    toInsert.add(toMessageEntity(contextId, entry.getValue(), now));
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
        MqMessageRecordEntity record = findMessageRecord(contextId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.get miss, contextId={}, messageId={}", contextId, messageId);
            return null;
        }
        T payload = decodeObject(record.getPayload(), "payload");
        Map<String, String> headers = decodeObject(record.getHeaders(), Map.class.getName());
        MqMessageIncomeVO<R, T> vo = MqMessageIncomeVO.<R, T>builder().messageId(record.getMessageId())
            .businessId(record.getBusinessId()).payload(payload).headers(headers).flag(record.getFlag()).build();
        log.debug("[MQ-v2] db recorder.get hit, contextId={}, messageId={}", contextId, messageId);
        return vo;
    }

    /**
     * 建档发送记录：同 messageId 已存在时保留首条并回 false
     *
     * @param record 发送记录，messageId 不为空
     * @return true=新建建档成功，false=同 messageId 已存在
     */
    @Override
    public boolean recordSend(MqSendRecordVO<T> record) {
        AssertUtil.isTrueSystemError(record == null || StrUtil.isEmpty(record.getMessageId()))
            .i18n("mq.v2.send.record.message.id.required").throwIt();
        MqSendRecordEntity existing = findSendRecord(record.getMessageId());
        if (existing != null) {
            log.debug("[MQ-v2] db recorder.recordSend duplicated, messageId={}", record.getMessageId());
            return false;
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
        MqSendRecordEntity entity = toSendEntity(record);
        sendRecordMapper.insert(entity);
        log.debug("[MQ-v2] db recorder.recordSend created, messageId={}, status={}, topic={}, routeKey={}",
            record.getMessageId(), record.getStatus(), record.getTopic(), record.getRouteKey());
        return true;
    }

    /**
     * 推进发送记录状态：SENT 时补记发送时间，异常时留失败摘要，记录不存在时忽略
     *
     * @param messageId 消息ID
     * @param status    目标状态
     * @param error     失败原因，成功时为 null
     */
    @Override
    public void updateSend(String messageId, MqSendStatusEnum status, Exception error) {
        if (StrUtil.isEmpty(messageId) || status == null) {
            log.debug("[MQ-v2] db recorder.updateSend skip, blank messageId or status");
            return;
        }
        MqSendRecordEntity existing = findSendRecord(messageId);
        if (existing == null) {
            log.debug("[MQ-v2] db recorder.updateSend miss, messageId={}", messageId);
            return;
        }
        Date now = new Date();
        MqSendRecordEntity update = new MqSendRecordEntity();
        update.setId(existing.getId());
        update.setStatus(status.getCode());
        update.setStatusTime(now);
        if (status == MqSendStatusEnum.SENT) {
            update.setSendTime(now);
        }
        if (error != null) {
            update.setErrorMessage(summarizeException(error));
        }
        int affected = sendRecordMapper.updateByPrimaryKeySelective(update);
        log.debug("[MQ-v2] db recorder.updateSend to {}, messageId={}, affected={}", status, messageId, affected);
    }

    /**
     * 按消息ID回查发送记录，按状态保留期过滤（PENDING/SEND_FAILED 7 天、SENT 3 天，超期视为不存在）
     *
     * @param messageId 消息ID
     * @return 发送记录VO，不存在或已超期返回 null
     */
    @Override
    public MqSendRecordVO<T> getSend(String messageId) {
        if (StrUtil.isEmpty(messageId)) {
            return null;
        }
        MqSendRecordEntity entity = findSendRecord(messageId);
        if (entity == null) {
            log.debug("[MQ-v2] db recorder.getSend miss, messageId={}", messageId);
            return null;
        }
        MqSendRecordVO<T> record = toSendVO(entity);
        LocalDateTime baseline = record.getStatusTime() == null ? record.getCreateTime() : record.getStatusTime();
        if (baseline != null
            && Duration.between(baseline, LocalDateTime.now()).compareTo(retentionOf(record.getStatus())) > 0) {
            log.debug("[MQ-v2] db recorder.getSend expired, messageId={}", messageId);
            return null;
        }
        log.debug("[MQ-v2] db recorder.getSend hit, messageId={}, status={}", messageId, record.getStatus());
        return record;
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
        MqMessageRecordEntity record = findMessageRecord(contextId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.updateFlag miss, contextId={}, messageId={}", contextId, messageId);
            return;
        }
        MqMessageRecordEntity update = new MqMessageRecordEntity();
        update.setId(record.getId());
        update.setFlag(flag.getCode());
        update.setUpdateTime(new Date());
        int affected = messageRecordMapper.updateByPrimaryKeySelective(update);
        log.debug("[MQ-v2] db recorder.updateFlag to {}, contextId={}, messageId={}, affected={}", flag, contextId,
            messageId, affected);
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
        MqMessageRecordEntity record = findMessageRecord(contextId, messageId);
        if (record == null) {
            log.debug("[MQ-v2] db recorder.errorFlag miss, contextId={}, messageId={}", contextId, messageId);
            return;
        }
        MqMessageRecordEntity update = new MqMessageRecordEntity();
        update.setId(record.getId());
        update.setFlag(MqMessageStatusEnum.FAILED.getCode());
        update.setErrorMessage(summarizeException(e));
        update.setUpdateTime(new Date());
        int affected = messageRecordMapper.updateByPrimaryKeySelective(update);
        log.debug("[MQ-v2] db recorder.errorFlag to FAILED, contextId={}, messageId={}, affected={}, error={}",
            contextId, messageId, affected, e == null ? null : e.getClass().getName());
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
        List<MqConsumeRecordEntity> entities = new ArrayList<>(record.size());
        for (MqConsumeVO<T> row : record) {
            if (row != null) {
                entities.add(toConsumeEntity(contextId, row));
            }
        }
        if (entities.isEmpty()) {
            log.debug("[MQ-v2] db recorder.recordConsume skip all-null ledger, contextId={}", contextId);
            return 0;
        }
        consumeRecordMapper.insertList(entities);
        log.debug("[MQ-v2] db recorder.recordConsume append {} rows, contextId={}", entities.size(), contextId);
        return entities.size();
    }

    /**
     * 按 contextId + messageId 查询主记录（重复行场景按创建时间、主键倒序取首行）
     *
     * @param contextId 上下文作用域
     * @param messageId 消息ID
     * @return 主记录实体，不存在返回 null
     */
    private MqMessageRecordEntity findMessageRecord(Long contextId, String messageId) {
        var builder = QueryEngine.getEntityQueryWrapper(MqMessageRecordEntity.class).query()
            .where()
            .equal(MqMessageRecordEntity::getContextId, contextId)
            .equal(MqMessageRecordEntity::getMessageId, messageId)
            .pour();
        builder.getOrderSupport().ifPresent(order -> {
            order.orderByDesc(MqMessageRecordEntity::getCreateTime);
            order.orderByDesc(MqMessageRecordEntity::getId);
        });
        return builder.fetchOne();
    }

    /**
     * 批量查询已存在的消息ID（建档判存，按 IN 上限分批）
     *
     * @param contextId  上下文作用域
     * @param messageIds 待判存的消息ID集合
     * @return 已存在的消息ID集合
     */
    private Set<String> queryExistingMessageIds(Long contextId, Set<String> messageIds) {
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
     * 按 messageId 查询发送记录（重复行场景按创建时间、主键倒序取首行）
     *
     * @param messageId 消息ID
     * @return 发送记录实体，不存在返回 null
     */
    private MqSendRecordEntity findSendRecord(String messageId) {
        var builder = QueryEngine.getEntityQueryWrapper(MqSendRecordEntity.class).query()
            .where()
            .equal(MqSendRecordEntity::getMessageId, messageId)
            .pour();
        builder.getOrderSupport().ifPresent(order -> {
            order.orderByDesc(MqSendRecordEntity::getCreateTime);
            order.orderByDesc(MqSendRecordEntity::getId);
        });
        return builder.fetchOne();
    }

    /**
     * 主记录VO转实体（payload/headers 序列化后落库）
     *
     * @param contextId 上下文作用域
     * @param vo        消息主记录VO
     * @param now       建档时间
     * @return 主记录实体
     */
    private MqMessageRecordEntity toMessageEntity(Long contextId, MqMessageIncomeVO<R, T> vo, Date now) {
        MqMessageRecordEntity entity = new MqMessageRecordEntity();
        entity.setContextId(contextId);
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
        entity.setContextId(contextId);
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
     * 发送记录VO转实体（payload/headers 序列化后落库）
     *
     * @param record 发送记录VO
     * @return 发送记录实体
     */
    private MqSendRecordEntity toSendEntity(MqSendRecordVO<T> record) {
        MqSendRecordEntity entity = new MqSendRecordEntity();
        entity.setMessageId(record.getMessageId());
        entity.setBusinessId(record.getBusinessId());
        entity.setTopic(record.getTopic());
        entity.setRouteKey(record.getRouteKey());
        entity.setPayloadFormat(record.getPayloadFormat());
        entity.setPayloadType(record.getPayloadType());
        entity.setPayload(encodeObject(record.getPayload(),
            record.getPayload() == null ? record.getPayloadType() : record.getPayload().getClass().getName()));
        entity.setHeaders(encodeObject(record.getHeaders(), Map.class.getName()));
        MqSendStatusEnum status = record.getStatus() == null ? MqSendStatusEnum.PENDING : record.getStatus();
        entity.setStatus(status.getCode());
        entity.setCreateTime(toDate(record.getCreateTime()));
        entity.setStatusTime(toDate(record.getStatusTime()));
        entity.setSendTime(toDate(record.getSendTime()));
        entity.setErrorMessage(record.getErrorMessage());
        return entity;
    }

    /**
     * 发送记录实体转VO（payload/headers 反序列化还原）
     *
     * @param entity 发送记录实体
     * @return 发送记录VO
     */
    private MqSendRecordVO<T> toSendVO(MqSendRecordEntity entity) {
        T payload = decodeObject(entity.getPayload(), entity.getPayloadType());
        Map<String, String> headers = decodeObject(entity.getHeaders(), Map.class.getName());
        MqSendStatusEnum status = entity.getStatus() == null ? null
            : EnumUtil.valueOf(MqSendStatusEnum.class, entity.getStatus());
        return MqSendRecordVO.<T>builder().messageId(entity.getMessageId()).businessId(entity.getBusinessId())
            .topic(entity.getTopic()).routeKey(entity.getRouteKey()).payloadFormat(entity.getPayloadFormat())
            .payloadType(entity.getPayloadType()).payload(payload).headers(headers).status(status)
            .createTime(toLocalDateTime(entity.getCreateTime())).statusTime(toLocalDateTime(entity.getStatusTime()))
            .sendTime(toLocalDateTime(entity.getSendTime())).errorMessage(entity.getErrorMessage()).build();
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
     * 按状态取发送记录保留时长：关键状态 7 天，已完成 3 天
     *
     * @param status 发送状态，可为空（按关键状态处理）
     * @return 保留时长
     */
    private Duration retentionOf(MqSendStatusEnum status) {
        return status == MqSendStatusEnum.SENT ? SEND_DONE_RETENTION : SEND_KEY_RETENTION;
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
     * LocalDateTime 转 Date（系统默认时区）
     *
     * @param time 本地时间，可为空
     * @return 日期，空值返回 null
     */
    private Date toDate(LocalDateTime time) {
        return time == null ? null : Date.from(time.atZone(ZoneId.systemDefault()).toInstant());
    }

    /**
     * Date 转 LocalDateTime（系统默认时区）
     *
     * @param date 日期，可为空
     * @return 本地时间，空值返回 null
     */
    private LocalDateTime toLocalDateTime(Date date) {
        return date == null ? null : LocalDateTime.ofInstant(date.toInstant(), ZoneId.systemDefault());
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

}
