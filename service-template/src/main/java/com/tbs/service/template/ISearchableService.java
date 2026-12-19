package com.tbs.service.template;

import com.tbs.common.data.PageVO;
import com.tbs.sql.criteria.IPage;
import com.tbs.sql.criteria.IQueryCriteria;

import java.util.List;

/**
 * 查询服务接口
 *
 * @param <E> 实体类型
 * @param <K> 主键类型
 * @author abstergo
 */
public interface ISearchableService<E, K> {

    /**
     * 分页查询
     *
     * @param qo   查询条件
     * @param page 分页参数
     * @return 分页结果
     */
    PageVO<E> queryAndPage(IQueryCriteria qo, IPage page);

    /**
     * 条件查询
     *
     * @param qo   查询条件
     * @param page 分页参数
     * @return 实体列表
     */
    List<E> query(IQueryCriteria qo, IPage page);

    /**
     * 根据id查询
     *
     * @param id 主键值
     * @return 实体对象
     */
    E queryById(K id);

    /**
     * 根据id批量查询
     *
     * @param ids 主键列表
     * @return 实体列表
     */
    List<E> queryByIds(List<K> ids);
}
