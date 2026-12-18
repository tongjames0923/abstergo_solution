package com.tbs.service.template;

import com.tbs.common.util.base.CollUtil;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.mapper.IFrameworkMapper;

import java.util.List;
import java.util.Objects;

/**
 * 物理删除全功能服务模板
 *
 * @param <T> 实体类型
 * @param <K> 主键类型
 * @param <M> Mapper类型
 * @author tongj
 */
public abstract class AbstractPhysicDeleteFullFeatureServiceTemplate<T extends IIdentifiable<K>, K, M extends IFrameworkMapper<T, K>>
    extends AbstractFullFeatureServiceTemplate<T, K, M> {

    @Override
    protected int commitDelete(List<T> entityList) {
        if (CollUtil.isEmpty(entityList)) {
            return 0;
        }
        return getMapper().deleteByIdList(
            entityList.stream().filter(Objects::nonNull).map(IIdentifiable::getId).filter(Objects::nonNull).toList());
    }

    @Override
    public boolean isDeleted(T entity) {
        return entity == null;
    }
}
