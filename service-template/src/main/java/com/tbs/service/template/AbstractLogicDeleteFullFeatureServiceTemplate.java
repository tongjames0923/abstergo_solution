package com.tbs.service.template;

import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.util.base.CollUtil;
import com.tbs.service.template.entity.IFlagable;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.mapper.IFrameworkMapper;

import java.util.List;
import java.util.Objects;

/**
 * 逻辑删除的完整功能服务模板
 *
 * @param <T> 实体类型
 * @param <K> 主键类型
 * @param <M> Mapper类型
 * @author tongj
 */
public abstract class AbstractLogicDeleteFullFeatureServiceTemplate<T extends IIdentifiable<K> & IFlagable, K, M extends IFrameworkMapper<T, K>>
    extends AbstractFullFeatureServiceTemplate<T, K, M> {

    /**
     * 获取禁用的标志
     *
     * @return 删除标志值
     */
    protected abstract Integer getFlagDeleted();

    @Override
    protected T handleDeleteBeforeCommit(T entity) throws FormattedRuntimeException {
        if (entity == null) {
            return entity;
        }
        entity.setFlag(getFlagDeleted());
        return entity;
    }

    @Override
    protected int commitDelete(List<T> entityList) {
        if (CollUtil.isEmpty(entityList)) {
            return 0;
        }
        return getMapper().updateByPrimaryKeyList(entityList);
    }

    @Override
    public boolean isDeleted(T entity) {
        return entity != null && Objects.equals(entity.getFlag(), getFlagDeleted());
    }
}
