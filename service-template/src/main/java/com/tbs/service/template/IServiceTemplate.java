package com.tbs.service.template;

/**
 * 标准服务模板接口
 *
 * @param <E> 实体类型
 * @param <K> 主键类型
 * @author abstergo
 */
public interface IServiceTemplate<E, K>
    extends ISaveableService<E, K>, IDeleteableService<E, K>, ISearchableService<E, K> {

    /**
     * 是否使用数据权限
     *
     * @return 使用数据权限返回 true
     */
    public default boolean useDataScope() {
        return false;
    }
}
