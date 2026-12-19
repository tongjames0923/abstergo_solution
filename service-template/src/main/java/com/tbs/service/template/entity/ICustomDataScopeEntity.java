package com.tbs.service.template.entity;

/**
 * 自定义数据权限范围契约
 *
 * @author abstergo
 */
public interface ICustomDataScopeEntity {

    /**
     * 获取数据权限范围类型
     *
     * @return 数据权限范围类型
     */
    String getDataScopeType();

    /**
     * 设置数据权限范围类型
     *
     * @param dateScopeType 数据权限范围类型
     */
    void setDataScopeType(String dateScopeType);

    /**
     * 获取数据权限范围值
     *
     * @return 数据权限范围值
     */
    String getDataScopeValue();

    /**
     * 设置数据权限范围值
     *
     * @param dataScopeValue 数据权限范围值
     */
    void setDataScopeValue(String dataScopeValue);
}
