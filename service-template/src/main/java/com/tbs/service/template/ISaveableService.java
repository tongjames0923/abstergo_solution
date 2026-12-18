package com.tbs.service.template;

import java.util.List;

/**
 * 保存服务接口
 *
 * @param <E> 实体类型
 * @param <K> 主键类型
 * @author abstergo
 */
public interface ISaveableService<E, K> {

    /**
     * 保存实体
     *
     * @param entity 待保存实体
     * @return 保存后的实体列表
     */
    List<E> save(E entity);

    /**
     * 批量保存
     *
     * @param entityList
     * @return
     */
    List<E> saveBatch(List<E> entityList);

}
