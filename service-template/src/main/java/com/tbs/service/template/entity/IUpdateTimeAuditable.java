package com.tbs.service.template.entity;

import java.util.Date;

/**
 * 更新时间审计契约
 *
 * @author abstergo
 */
public interface IUpdateTimeAuditable {

    /**
     * 设置更新时间
     *
     * @param updateTime 更新时间
     */
    void setUpdateTime(Date updateTime);

    /**
     * 获取更新时间
     *
     * @return 更新时间
     */
    Date getUpdateTime();
}
