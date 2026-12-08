package com.tbs.shared.mapper.oss;

import com.tbs.shared.pojo.entity.oss.SysFileEntity;
import com.tbs.sql.mapper.IFrameworkMapper;
import org.springframework.stereotype.Repository;

/**
 * OSS文件登记Mapper
 *
 * @author abstergo
 * @since 1.0.0
 */
@Repository
public interface SysFileMapper extends IFrameworkMapper<SysFileEntity, Long> {
}
