package com.tbs.service.template.entity;

/**
 * 更新人审计契约
 *
 * @param <UK> 更新人ID类型
 * @author abstergo
 */
public interface ICommonUpdateAuditable<UK> extends IUpdateTimeAuditable {

    /**
     * 获取更新人
     *
     * @return 更新人ID
     */
    UK getUpdateBy();

    /**
     * 设置更新人
     *
     * @param updateUser 更新人ID
     */
    void setUpdateBy(UK updateUser);
}
