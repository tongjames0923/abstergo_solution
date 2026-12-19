package com.tbs.service.template.entity;

/**
 * 删除人审计契约
 *
 * @param <UK> 删除人ID类型
 * @author abstergo
 */
public interface ICommonDeleteAuditable<UK> extends IDeleteTimeAuditable {

    /**
     * 获取删除人
     *
     * @return 删除人ID
     */
    UK getDeleteBy();

    /**
     * 设置删除人
     *
     * @param deleteBy 删除人ID
     */
    void setDeleteBy(UK deleteBy);
}
