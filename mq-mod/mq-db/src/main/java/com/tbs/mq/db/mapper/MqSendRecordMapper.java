package com.tbs.mq.db.mapper;

import com.tbs.mq.db.entity.MqSendRecordEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.springframework.stereotype.Repository;

/**
 * MQ 发送记录 Mapper
 * <p>
 * 单表写入与主键更新走 {@link IFrameworkMapper} 通用能力，按 messageId 查询走 QueryEngine。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Repository
public interface MqSendRecordMapper extends IFrameworkMapper<MqSendRecordEntity, Long> {
}
