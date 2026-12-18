package com.tbs.service.template.entity;

/**
 * 状态标志契约
 *
 * @author wangyang
 */
public interface IFlagable {

    /**
     * 获取状态标志
     *
     * @return 状态标志
     */
    Integer getFlag();

    /**
     * 设置状态标志
     *
     * @param flag 状态标志
     */
    void setFlag(Integer flag);
}
