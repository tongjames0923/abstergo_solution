package com.tbs.service.template.entity;

/**
 * 创建人审计契约
 *
 * @param <UK> 创建人ID类型
 * @author abstergo
 */
public interface ICommonCreateAuditable<UK> extends ICreateTimeAuditable {

    /**
     * 设置创建人
     *
     * @param creator 创建人ID
     */
    void setCreateBy(UK creator);

    /**
     * 获取创建人
     *
     * @return 创建人ID
     */
    UK getCreateBy();
}
