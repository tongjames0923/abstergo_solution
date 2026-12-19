package com.tbs.service.template.entity;

import java.util.Date;

/**
 * 删除时间审计契约
 *
 * @author abstergo
 */
public interface IDeleteTimeAuditable {

    /**
     * 设置删除时间
     *
     * @param deleteTime 删除时间
     */
    void setDeleteTime(Date deleteTime);

    /**
     * 获取删除时间
     *
     * @return 删除时间
     */
    Date getDeleteTime();
}
