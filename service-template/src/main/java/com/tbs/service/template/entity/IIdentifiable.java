package com.tbs.service.template.entity;

/**
 * 主键标识契约
 *
 * @param <K> 主键类型
 * @author tongj
 */
public interface IIdentifiable<K> {

    /**
     * 获取主键
     *
     * @return 主键值
     */
    K getId();

    /**
     * 设置主键
     *
     * @param id 主键值
     */
    void setId(K id);
}
