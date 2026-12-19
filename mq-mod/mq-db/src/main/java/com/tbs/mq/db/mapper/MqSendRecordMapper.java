package com.tbs.mq.db.mapper;

import com.tbs.mq.db.entity.MqSendRecordEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.springframework.stereotype.Repository;

/**
 * MQ 发送记录 Mapper
 * <p>
 * 发送记录为 insert-only 流水表：只走 {@link IFrameworkMapper} 的批量/单条插入，
 * 按 messageId 回查走 QueryEngine（按主键倒序取最新流水）。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Repository
public interface MqSendRecordMapper extends IFrameworkMapper<MqSendRecordEntity, Long> {
}
