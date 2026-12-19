package com.tbs.mq.db.mapper;

import com.tbs.mq.db.entity.MqConsumeRecordEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.springframework.stereotype.Repository;

/**
 * MQ 消费台账 Mapper
 * <p>
 * 当前只做批量写入（{@code insertList}），由记录会话事务保证原子提交。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Repository
public interface MqConsumeRecordMapper extends IFrameworkMapper<MqConsumeRecordEntity, Long> {
}
