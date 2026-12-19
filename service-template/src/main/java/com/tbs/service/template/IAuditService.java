package com.tbs.service.template;

/**
 * 审计服务接口
 *
 * @param <E>  实体类型
 * @param <K>  主键类型
 * @param <UK> 用户ID类型
 * @author abstergo
 */
public interface IAuditService<E, K, UK> {

    /**
     * 获取当前用户ID
     *
     * @return 当前用户ID
     */
    UK getCurrentUserId();

    /**
     * 创建前审计处理
     *
     * @param entity 待创建实体
     * @return 审计处理后的实体
     */
    E onCreate(E entity);

    /**
     * 更新前审计处理
     *
     * @param entity 待更新实体
     * @return 审计处理后的实体
     */
    E onUpdate(E entity);

    /**
     * 删除前审计处理
     *
     * @param entity 待删除实体
     * @return 审计处理后的实体
     */
    E onDelete(E entity);
}
