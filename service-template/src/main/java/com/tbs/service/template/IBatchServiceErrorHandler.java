package com.tbs.service.template;

/**
 * 批量服务错误处理器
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
