package com.tbs.mq.db.mapper;

import com.tbs.mq.db.entity.MqMessageRecordEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.springframework.stereotype.Repository;

/**
 * MQ 消息主记录 Mapper
 * <p>
 * 单表写入与主键更新走 {@link IFrameworkMapper} 通用能力，业务条件查询走 QueryEngine。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Repository
public interface MqMessageRecordMapper extends IFrameworkMapper<MqMessageRecordEntity, Long> {
}
