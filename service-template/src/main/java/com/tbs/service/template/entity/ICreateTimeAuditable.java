package com.tbs.service.template.entity;

import java.util.Date;

/**
 * 创建时间审计契约
 *
 * @author abstergo
 */
public interface ICreateTimeAuditable {

    /**
     * 设置创建时间
     *
     * @param createTime 创建时间
     */
    void setCreateTime(Date createTime);

    /**
     * 获取创建时间
     *
     * @return 创建时间
     */
    Date getCreateTime();
}
