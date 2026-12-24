package com.tbs.service.template;

import com.tbs.cache.CacheUtils;
import com.tbs.common.data.PageVO;
import com.tbs.common.data.ValueWrapper;
import com.tbs.common.delegate.IDelegateInvoker;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.PageUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.service.template.constant.SharedI18nConstant;
import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.builder.ISqlBuildContext;
import com.tbs.sql.builder.ImportedISqlBuildContext;
import com.tbs.sql.criteria.IPage;
import com.tbs.sql.criteria.IQueryCriteria;
import com.tbs.sql.mapper.IFrameworkMapper;
import com.tbs.sql.mapper.impl.ConditionBuilder;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.framework.AopContext;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 全功能服务模板类 实现了基础的CRUD操作模板，提供可扩展的业务逻辑钩子方法
 * <p>
 * 写入口统一使用 @Transactional 管理事务边界；批量操作逐项回调错误处理器决定整批回滚或跳过单项；
 * 主键缓存只服务按主键查询，失效与回填在事务提交后执行。
 * </p>
 *
 * @param <T> 实体类型（必须实现IIdentifiable接口）
 * @param <K> 主键类型
 * @param <M> Mapper类型
 * @author abstergo
 */
@Slf4j
public abstract class AbstractFullFeatureServiceTemplate<T extends IIdentifiable<K>, K, M extends IFrameworkMapper<T, K>>
    extends AbstractService<T, K, M> implements IServiceTemplate<T, K> {

    private static final int CREATE = 0;
    private static final int UPDATE = 1;
    private static final int DELETE = 2;

    /**
     * 获取PageVO构建类
     *
     * @return PageVO构建器类型
     */
    protected abstract Class<? extends IDelegateInvoker> pageVoBuildType();

    /**
     * 删除逻辑处理前的准备
     *
     * @param entity 待删除实体
     * @return 处理后的待删除实体
     * @throws FormattedRuntimeException 删除准备失败
     */
    protected T handleDeleteBeforeCommit(T entity) throws FormattedRuntimeException {
        return entity;
    }

    /**
     * 插入逻辑处理前的准备
     *
     * @param entity 待保存实体
     * @return 处理后的待保存实体
     * @throws FormattedRuntimeException 校验失败
     */
    protected T handleInsertBeforeCommit(T entity) throws FormattedRuntimeException {
        return entity;
    }

    /**
     * 更新逻辑处理前的准备
     * <p>
     * 在 compareAndUpdateValue 合并旧值之后、提交更新之前调用，默认直接返回入参实体。
     * </p>
     *
     * @param entity 已合并旧值的待更新实体
     * @return 最终待更新实体
     * @throws FormattedRuntimeException 校验失败
     */
    protected T handleUpdateBeforeCommit(T entity) throws FormattedRuntimeException {
        return entity;
    }

    /**
     * 提交删除逻辑处理
     *
     * @param entityList 已通过前置处理的待删除实体列表
     * @return 受影响行数
     */
    protected abstract int commitDelete(List<T> entityList);

    /**
     * 提交插入执行方法
     *
     * @param entityList 已通过前置处理的待插入实体列表
     * @return 实际提交的实体列表
     */
    protected List<T> commitInsert(List<T> entityList) {
        if (CollUtil.isEmpty(entityList)) {
            return CollUtil.emptyList();
        }
        var r = entityList.stream().filter(Objects::nonNull).collect(Collectors.toList());
        if (CollUtil.isEmpty(r)) {
            return CollUtil.emptyList();
        }
        getMapper().insertBatch(r);
        return entityList;
    }

    /**
     * 提交更新执行方法
     *
     * @param entityList 已通过前置处理的待更新实体列表
     * @return 受影响行数
     */
    protected int commitUpdate(List<T> entityList) {
        if (CollUtil.isEmpty(entityList)) {
            return 0;
        }
        var r = entityList.stream().filter(Objects::nonNull).collect(Collectors.toList());
        if (CollUtil.isEmpty(r)) {
            return 0;
        }

        return getMapper().updateByPrimaryKeyList(r);
    }

    /**
     * 对比新值与旧值的区别后返回最终的值
     *
     * @param newOne 新实体
     * @param oldOne 旧实体
     * @return 合并后的实体
     */
    protected abstract T compareAndUpdateValue(T newOne, T oldOne);

    /**
     * 按主键删除，事务提交后失效主键缓存
     *
     * @param id 主键值
     * @return 实际删除数量
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int deleteById(K id) {
        return deleteByIds(CollUtil.of(id).toList());
    }

    /**
     * 按主键批量删除，单项失败由批量错误处理器决定是否整批回滚，缓存失效在事务提交后执行
     *
     * @param ids 主键集合
     * @return 实际删除数量
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public int deleteByIds(Collection<K> ids) {
        if (CollUtil.isEmpty(ids)) {
            log.debug("deleteByIds: ids is empty");
            return 0;
        }
        var entityList = queryByIdsFromDb(ids);
        if (CollUtil.isEmpty(entityList)) {
            log.debug("deleteByIds: entityList is empty");
            return 0;
        }
        entityList = entityList.stream().filter(v -> {
            return !getInstance().isDeleted(v);
        }).toList();
        if (CollUtil.isEmpty(entityList)) {
            log.debug("deleteByIds: entityList are all deleted");
            return 0;
        }
        List<T> finalEntityList = new ArrayList<>(entityList.size());
        entityList.forEach(v -> {
            try {
                var e = getInstance().handleDeleteBeforeCommit(v);
                this.auditFunction(ValueWrapper.of(e), DELETE);
                finalEntityList.add(e);
                afterCommit(() -> afterDeleteCommitted(e));
            } catch (Exception e) {
                getBatchServiceErrorHandlerOrDefault().onDeleteError(e, v);
                return;
            }
        });
        return getInstance().commitDelete(finalEntityList);

    }

    /**
     * 批量保存，单项失败由批量错误处理器决定是否整批回滚，缓存失效在事务提交后执行
     *
     * @param entityList 待保存实体列表
     * @return 实际保存的实体列表
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public List<T> saveBatch(List<T> entityList) {
        if (CollUtil.isEmpty(entityList)) {
            return CollUtil.emptyList();
        }
        final List<T> updateLs = new ArrayList<>(entityList.size());
        final List<T> insertLs = new ArrayList<>(entityList.size());
        entityList.stream().filter(Objects::nonNull).forEach(v -> {
            if (v.getId() == null) {
                insertLs.add(v);
            } else {
                updateLs.add(v);
            }
        });
        List<T> rs = new LinkedList<>();
        if (CollUtil.isNotEmpty(updateLs)) {
            Map<K, T> updateMap = queryByIdsFromDb(updateLs.stream().map(T::getId).toList()).stream()
                .collect(Collectors.toMap(T::getId, Function.identity()));

            var finalUpdateLs = updateLs.stream().map(v -> {
                var oldOne = updateMap.getOrDefault(v.getId(), null);
                try {

                    AssertUtil.isTrue(Objects.isNull(oldOne)).i18n(SharedI18nConstant.CRUD_UPDATE_ENTITY_NOT_EXISTS)
                        .throwIt();
                    var e = compareAndUpdateValue(v, oldOne);
                    e = handleUpdateBeforeCommit(e);
                    auditFunction(ValueWrapper.of(e), UPDATE);
                    T finalE = e;
                    afterCommit(() -> afterUpdateCommitted(finalE));
                    return e;
                } catch (Exception e) {
                    getBatchServiceErrorHandlerOrDefault().onUpdateError(e, v, oldOne);
                    return null;
                }

            }).filter(Objects::nonNull).toList();
            getInstance().commitUpdate(finalUpdateLs);
            rs.addAll(finalUpdateLs);
        }
        if (CollUtil.isNotEmpty(insertLs)) {
            var finalInsertLs = insertLs.stream().map(v -> {
                try {
                    v = handleInsertBeforeCommit(v);
                    auditFunction(ValueWrapper.of(v), CREATE);
                    T finalV = v;
                    afterCommit(() -> afterInsertCommitted(finalV));
                } catch (Exception e) {
                    getBatchServiceErrorHandlerOrDefault().onInsertError(e, v);
                    return null;
                }
                return v;
            }).filter(Objects::nonNull).toList();
            getInstance().commitInsert(finalInsertLs);
            rs.addAll(finalInsertLs);
        }
        return rs;
    }

    /**
     * 保存单条实体，内部委托批量保存
     *
     * @param entity 待保存实体
     * @return 实际保存的实体列表
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public List<T> save(T entity) {
        return saveBatch(CollUtil.of(entity).toList());
    }

    /**
     * 执行审计回调
     *
     * @param r    实体包装器，审计结果回写到包装器
     * @param flag 操作类型：0创建、1更新、2删除
     */
    private void auditFunction(ValueWrapper<T> r, int flag) {
        getAuditServiceSupport().ifPresent((s) -> {
            if (r.get().isPresent()) {
                if (flag == UPDATE) {
                    r.set(s.onUpdate(r.get().get()));
                } else if (flag == CREATE) {
                    r.set(s.onCreate(r.get().get()));
                }
                if (flag == DELETE) {
                    r.set(s.onDelete(r.get().get()));
                }
            } else {
                log.warn(I18nUtil.get(SharedI18nConstant.CRUD_AUDIT_ENTITY_NOT_EXISTS));
            }
        });
    }

    @Override
    public PageVO<T> queryAndPage(IQueryCriteria qo, IPage page) {
        ImportedISqlBuildContext context = ConditionBuilder.buildSqlContext(qo);

        if (this.useDataScope()) {
            this.inUseDataScope(context);
        }
        Class<T> entityClass = (Class<T>)getEntity().getClass();
        return PageUtil.build(pageVoBuildType(), () -> getMapper().queryByQO(context, qo, page, entityClass),
            () -> getMapper().countByQO(context, qo, entityClass));
    }

    /**
     * 使用数据权限操作
     *
     * @param context SQL构建上下文
     */
    protected void inUseDataScope(ISqlBuildContext context) {

    }

    @Override
    public List<T> query(IQueryCriteria qo, IPage page) {
        Class<T> entityClass = (Class<T>)getEntity().getClass();
        var r = getMapper().queryByQO(qo, page, entityClass);
        return r;
    }

    /**
     * 按主键查询单个实体
     * <p>
     * 入参为 null 时返回 null，否则委托批量查询走缓存与回源。
     * </p>
     *
     * @param id 主键值
     * @return 实体对象，不存在或入参为 null 时返回 null
     */
    @Override
    public T queryById(K id) {
        if (id == null) {
            return null;
        }
        return CollUtil.getFirst(this.queryByIds(List.of(id)));
    }

    /**
     * 按主键批量查询实体
     * <p>
     * 先逐个主键读缓存，未命中的主键合并为一次批量查询后回填缓存，回填通过事务同步在提交后执行（无事务时立即执行）。返回结果不保证与入参顺序一致，也不做去重。
     * </p>
     *
     * @param ids 主键列表，允许包含 null（会被忽略）
     * @return 实体列表，入参为空或全部未命中时返回空列表
     */
    @Override
    public List<T> queryByIds(List<K> ids) {
        if (CollUtil.isEmpty(ids)) {
            return CollUtil.emptyList();
        }
        List<T> r = new ArrayList<>(ids.size());
        List<K> notCached = new ArrayList<>(ids.size());
        for (var id : ids) {
            if (id == null) {
                continue;
            }
            List<T> cached = CacheUtils.getInstance().cacheableGet(idCacheKey(id));
            if (cached == null) {
                notCached.add(id);
            } else {
                r.addAll(cached);
            }
        }
        if (CollUtil.isEmpty(notCached)) {
            return r;
        }
        List<T> notCachedResult = getMapper().selectByIdList(notCached);
        if (CollUtil.isNotEmpty(notCachedResult)) {
            List<T> toCache = new ArrayList<>(notCachedResult.size());
            notCachedResult.forEach((v) -> {
                if (v == null) {
                    return;
                }
                r.add(v);
                if (v.getId() != null) {
                    toCache.add(v);
                }
            });
            cacheAfterCommit(toCache);
        }
        return r;
    }

    /**
     * 绕过缓存按主键直查数据库
     * <p>
     * 写路径（更新、删除）读取旧值必须绕开缓存，避免业务钩子原地修改缓存中的实体引用， 导致未提交数据或回滚后的脏数据残留在缓存中。
     * </p>
     *
     * @param ids 主键集合，允许包含 null（会被过滤）
     * @return 数据库中的实体列表，不存在时返回空列表
     */
    private List<T> queryByIdsFromDb(Collection<K> ids) {
        if (CollUtil.isEmpty(ids)) {
            return CollUtil.emptyList();
        }
        return getMapper().selectByIdList(ids.stream().filter(Objects::nonNull).toList());
    }

    /**
     * 提交后回填主键缓存，无事务时立即回填
     *
     * @param entities 待写入缓存的实体列表
     */
    private void cacheAfterCommit(List<T> entities) {
        entities.forEach(v -> {
            String cacheKey = idCacheKey(v.getId());
            afterCommit(() -> CacheUtils.getInstance().cacheableSet(cacheKey, v));
        });
    }

    /**
     * 删除提交后的处理，默认失效主键缓存
     *
     * @param entity 已删除的实体
     */
    protected void afterDeleteCommitted(T entity) {
        if (entity == null || entity.getId() == null) {
            return;
        }
        CacheUtils.getInstance().cacheableEvict(idCacheKey(entity.getId()));
    }

    /**
     * 更新提交后的处理，默认失效主键缓存
     *
     * @param entity 已更新的实体
     */
    protected void afterUpdateCommitted(T entity) {
        if (entity == null || entity.getId() == null) {
            return;
        }
        CacheUtils.getInstance().cacheableEvict(idCacheKey(entity.getId()));
    }

    /**
     * 插入提交后的处理，默认无操作
     *
     * @param entity 已插入的实体
     */
    protected void afterInsertCommitted(T entity) {
    }

    /**
     * 在事务提交后执行副作用，无事务时立即执行
     *
     * @param action 待执行动作
     */
    private void afterCommit(Runnable action) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            action.run();
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }

    /**
     * 在事务提交后失效主键缓存
     * <p>
     * 供绕过 save 模板、直接落库的状态流转或补偿写路径使用，避免下一次 queryById 读到旧实体。
     * 读操作若在写之前注册了回填回调，提交时先回填再失效，最终缓存仍为空。
     * </p>
     *
     * @param id 主键值
     */
    protected void evictIdCacheAfterCommit(K id) {
        if (id == null) {
            return;
        }
        afterCommit(() -> CacheUtils.getInstance().cacheableEvict(idCacheKey(id)));
    }

    /**
     * 构建按主键缓存的缓存键
     *
     * @param id 主键值
     * @return 缓存键
     */
    private String idCacheKey(K id) {
        return getEntity().getClass().getSimpleName() + ":" + id.toString();
    }

    /**
     * 获取代理对象
     *
     * @return 当前AOP代理对象
     */
    protected AbstractFullFeatureServiceTemplate<T, K, M> getInstance() {
        var r = (AbstractFullFeatureServiceTemplate<T, K, M>)AopContext.currentProxy();
        return r;
    }
}
