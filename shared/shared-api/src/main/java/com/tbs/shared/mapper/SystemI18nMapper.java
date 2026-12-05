package com.tbs.shared.mapper;

import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.apache.ibatis.annotations.Mapper;


/**
 * 系统国际化消息映射器
 *
 * @author abstergo
 */
@Mapper
public interface SystemI18nMapper extends IFrameworkMapper<SystemI18nMessageEntity, Long> {
}
