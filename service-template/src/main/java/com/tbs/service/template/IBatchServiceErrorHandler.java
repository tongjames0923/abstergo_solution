package com.tbs.service.template;

/**
 * 批量服务错误处理器
 * <p>
 * 事务边界由写入口的 @Transactional 统一管理；处理器决定单项失败是抛出异常触发整批回滚，还是仅记录日志跳过该项。
 * </p>
 *
 * @param <T> 实体类型
 * @author abstergo
 */
public interface IBatchServiceErrorHandler<T> {
    /**
     * 处理错误
     *
     * @param throwable 异常
     * @param entity    实体
     */
    void onDeleteError(Throwable throwable, T entity);

    /**
     * 处理错误
     *
     * @param throwable 异常
     * @param entity    实体
     */
    void onInsertError(Throwable throwable, T entity);

    /**
     * 处理错误
     *
     * @param throwable 异常
     * @param entity    实体
     */
    void onUpdateError(Throwable throwable, T entity, T oldEntity);
}
