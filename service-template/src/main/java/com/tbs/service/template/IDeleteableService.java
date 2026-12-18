package com.tbs.service.template;

import java.util.Collection;

/**
 * 删除服务接口
 *
 * @param <E> 实体类型
 * @param <K> 主键类型
 * @author abstergo
 */
public interface IDeleteableService<E, K> {

    /**
     * 根据id删除
     *
     * @param id 主键值
     * @return 被删除的实体
     */
    int deleteById(K id);

    /**
     * 批量删除
     *
     * @param ids 主键集合
     * @return 删除数量
     */
    int deleteByIds(Collection<K> ids);

    /**
     * 判断实体是否被删除
     *
     * @param entity 实体对象
     * @return 已删除返回 true
     */
    boolean isDeleted(E entity);
}
