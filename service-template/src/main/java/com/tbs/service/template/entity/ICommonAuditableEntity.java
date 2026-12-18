package com.tbs.service.template.entity;

/**
 * 常规支持增改审计的实体契约
 *
 * @param <K> 主键类型
 * @author abstergo
 */
public interface ICommonAuditableEntity<K>
    extends IBaseEntity<K>, ICommonCreateAuditable<K>, ICommonUpdateAuditable<K> {
}
