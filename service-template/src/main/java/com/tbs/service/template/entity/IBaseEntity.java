package com.tbs.service.template.entity;

import java.io.Serializable;

/**
 * 实体基础契约，统一主键标识与逻辑删除标志能力
 *
 * @param <K> 主键类型
 * @author tongj
 */
public interface IBaseEntity<K> extends IIdentifiable<K>, IFlagable, Serializable {

}
