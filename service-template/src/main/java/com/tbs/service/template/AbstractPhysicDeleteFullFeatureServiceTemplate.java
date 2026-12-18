package com.tbs.service.template;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.service.template.constant.SharedI18nConstant;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.mapper.IFrameworkMapper;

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
    protected T handleDelete(T deleteEntity) {
        AssertUtil.isTrue(deleteEntity == null).i18n(SharedI18nConstant.CRUD_DELETE_ENTITY_NOT_EXISTS)
            .params(deleteEntity).errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        getMapper().deleteByPrimaryKey(deleteEntity.getId());
        return deleteEntity;
    }

    @Override
    public boolean isDeleted(T entity) {
        return entity == null;
    }
}
