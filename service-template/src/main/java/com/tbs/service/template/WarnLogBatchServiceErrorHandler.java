package com.tbs.service.template;

import lombok.extern.slf4j.Slf4j;

/**
 * 批量服务错误处理器：仅输出警告日志，不中断后续处理
 *
 * @param <T> 实体类型
 * @author abstergo
 */
@Slf4j
public class WarnLogBatchServiceErrorHandler<T> implements IBatchServiceErrorHandler<T> {

    @Override
    public void onDeleteError(Throwable throwable, T entity) {
        log.warn("delete entity error, entity: {}", entity, throwable);
    }

    @Override
    public void onInsertError(Throwable throwable, T entity) {
        log.warn("insert entity error, entity: {}", entity, throwable);
    }

    @Override
    public void onUpdateError(Throwable throwable, T entity, T oldEntity) {
        log.warn("update entity error, entity: {}, old entity: {}", entity, oldEntity, throwable);
    }
}
