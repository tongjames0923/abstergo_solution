package com.tbs.service.template;

import com.tbs.sql.dsl.IEntityQueryWrapper;
import com.tbs.sql.dsl.IQueryBuilder;
import com.tbs.sql.mapper.IFrameworkMapper;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;

import java.util.Optional;

/**
 * 服务抽象基类，提供查询包装器、Mapper、实体模板与审计支持钩子
 *
 * @param <E>      实体类型
 * @param <K>      主键类型
 * @param <Mapper> Mapper类型
 * @author abstergo
 */
public abstract class AbstractService<E, K, Mapper extends IFrameworkMapper<E, K>> {

    @Resource
    private IEntityQueryWrapper<E> queryWrapper;
    private E entity;

    /**
     * 获取查询对象
     *
     * @return 实体查询包装器
     */
    protected IEntityQueryWrapper<E> getQueryWrapper() {
        return queryWrapper;
    }

    /**
     * 获取Mapper对象
     *
     * @return Mapper实例
     */
    protected abstract Mapper getMapper();

    /**
     * 获取查询构建器
     *
     * @return 查询构建器
     */
    protected IQueryBuilder<E> getQueryBuilder() {
        return getMapper().query();
    }

    /**
     * 创建一个新的实体对象
     *
     * @return 实体模板对象
     */
    protected abstract E newEntity();

    /**
     * 获取审计服务支持
     *
     * @return 审计服务实例，未提供时为空
     */
    protected Optional<IAuditService<E, K, ?>> getAuditServiceSupport() {
        return Optional.empty();
    }

    /**
     * 获取批量服务错误处理器
     * <p>
     * 默认原样抛出异常，子类可覆写以替换错误处理策略。
     * </p>
     *
     * @return 批量服务错误处理器
     */
    protected IBatchServiceErrorHandler<E> getBatchServiceErrorHandler() {
        return new DefaultBatchServiceErrorHandler<>();
    }

    /**
     * 获取批量服务错误处理器，子类返回空时回退到默认实现
     *
     * @return 非空的批量服务错误处理器
     */
    protected final IBatchServiceErrorHandler<E> getBatchServiceErrorHandlerOrDefault() {
        var handler = getBatchServiceErrorHandler();
        return handler == null ? new DefaultBatchServiceErrorHandler<>() : handler;
    }

    /**
     * 获取实体对象模板类
     * <p>
     * 仅用于读取实体类型等元信息，不承载业务状态。
     * </p>
     *
     * @return 实体模板对象
     */
    protected E getEntity() {
        return entity;
    }

    /**
     * 初始化实体模板并绑定查询包装器
     */
    @PostConstruct
    void init() {
        entity = newEntity();
        queryWrapper.makeQueryable(entity);
    }
}
