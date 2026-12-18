package com.tbs.service.template;

import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.service.template.constant.SharedI18nConstant;
import com.tbs.service.template.entity.IFlagable;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.mapper.IFrameworkMapper;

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
    protected T handleDelete(T disableEntity) {
        AssertUtil.isTrue(disableEntity == null).i18n(SharedI18nConstant.CRUD_DELETE_ENTITY_NOT_EXISTS)
            .params(disableEntity).errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        disableEntity.setFlag(getFlagDeleted());
        getInstance().updateBy(disableEntity);
        return disableEntity;
    }

    @Override
    public boolean isDeleted(T entity) {
        return entity != null && Objects.equals(entity.getFlag(), getFlagDeleted());
    }
}
