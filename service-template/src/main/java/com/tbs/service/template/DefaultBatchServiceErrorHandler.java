package com.tbs.service.template;

/**
 * 批量服务错误处理器：原样抛出捕获到的异常
 *
 * @param <T> 实体类型
 * @author abstergo
 */
public class DefaultBatchServiceErrorHandler<T> implements IBatchServiceErrorHandler<T> {

    @Override
    public void onDeleteError(Throwable throwable, T entity) {
        rethrow(throwable);
    }

    @Override
    public void onInsertError(Throwable throwable, T entity) {
        rethrow(throwable);
    }

    @Override
    public void onUpdateError(Throwable throwable, T entity, T oldEntity) {
        rethrow(throwable);
    }

    /**
     * 保留原始异常对象直接抛出，不做包装
     *
     * @param throwable 原始异常
     * @param <E>       异常类型
     * @throws E 原始异常
     */
    @SuppressWarnings("unchecked")
    private static <E extends Throwable> void rethrow(Throwable throwable) throws E {
        throw (E)throwable;
    }
}
