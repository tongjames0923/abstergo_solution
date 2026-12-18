package com.tbs.shared.interfaces.service;

import com.tbs.cache.CacheUtils;
import com.tbs.common.data.PageVO;
import com.tbs.common.data.ValueWrapper;
import com.tbs.common.delegate.IDelegateInvoker;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.PageUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.shared.constant.SharedI18nConstant;
import com.tbs.shared.pojo.IIdentifiable;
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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 全功能服务模板类 实现了基础的CRUD操作模板，提供可扩展的业务逻辑钩子方法
 *
 * @param <T> 实体类型（必须实现IBaseEntity接口）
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
     * @return
     */
    protected abstract Class<? extends IDelegateInvoker> pageVoBuildType();

    /**
     * 删除逻辑处理前的准备
     *
     * @throws FormattedRuntimeException
     */
    protected void deletePending(T entity) throws FormattedRuntimeException {

    }

    /**
     * 删除逻辑处理
     *
     * @param id
     */
    protected abstract T handleDelete(T entity);

    /**
     * 新增逻辑处理
     *
     * @param entity
     * @return
     */
    protected abstract T insertNew(T entity);

    /**
     * 更新逻辑处理
     *
     * @param entity
     * @return
     */
    protected List<T> updateBy(T entity) {
        getMapper().updateByPrimaryKey(entity);
        return List.of(entity);
    }

    /**
     * 对比新值与旧值的区别后返回最终的值
     *
     * @param newOne
     * @param oldOne
     * @return
     */
    protected abstract T compareAndUpdateValue(T newOne, T oldOne);

    @Transactional(rollbackFor = Exception.class)
    @Override
    public T deleteById(K id) {
        AssertUtil.isTrue(id == null).i18n(SharedI18nConstant.CRUD_DELETE_ID_EMPTY)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        var entity = queryByIdFromDb(id);
        if (getInstance().isDeleted(entity)) {
            return null;
        }
        getInstance().deletePending(entity);
        var value = ValueWrapper.of(entity);
        this.auditFunction(value, DELETE);
        entity = getInstance().handleDelete(value.get().orElse(null));
        CacheUtils.getInstance().cacheableEvict(idCacheKey(id));

        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public int deleteByIds(Collection<K> ids) {
        if (CollUtil.isEmpty(ids)) {
            return 0;
        }
        AtomicInteger atomicInteger = new AtomicInteger();
        ids.stream().forEach(id -> {
            getInstance().deleteById(id);
            atomicInteger.incrementAndGet();
        });

        return atomicInteger.get();
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public List<T> save(T entity) {
        AssertUtil.isTrue(entity == null).i18n(SharedI18nConstant.CRUD_SAVE_ENTITY_EMPTY)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        var r = ValueWrapper.of(entity);
        if (entity.getId() == null) {
            auditFunction(r, CREATE);
            if (r.get().isPresent()) {
                r.set(getInstance().insertNew(r.get().get()));
            } else {
                log.warn(I18nUtil.get(SharedI18nConstant.CRUD_SAVE_ENTITY_NOT_EXISTS));
            }
            if (r.get().isEmpty()) {
                log.warn(I18nUtil.get(SharedI18nConstant.CRUD_SAVE_ENTITY_NOT_EXISTS));
                return Collections.EMPTY_LIST;
            } else {
                return List.of(r.get().orElse(null));
            }

        } else {
            r.set(queryByIdFromDb(entity.getId()));
            AssertUtil.isTrue(r.get().isEmpty()).i18n(SharedI18nConstant.CRUD_UPDATE_ENTITY_NOT_EXISTS)
                .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
            r.set(getInstance().compareAndUpdateValue(entity, r.get().get()));
            auditFunction(r, UPDATE);
            if (r.get().isEmpty()) {
                log.warn(I18nUtil.get(SharedI18nConstant.CRUD_SAVE_ENTITY_NOT_EXISTS));
                return Collections.EMPTY_LIST;
            } else {
                r.set(CollUtil.of(getInstance().updateBy(r.get().get())).findFirstOrNull());
                CacheUtils.getInstance().cacheableEvict(idCacheKey(entity.getId()));
                return List.of(r.get().get());
            }
        }
    }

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
     * @return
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
     * 先逐个主键读缓存，未命中的主键合并为一次批量查询后回填缓存；缓存回填延迟到事务提交后执行，
     * 避免事务回滚或未提交数据进入缓存。返回结果不保证与入参顺序一致，也不做去重。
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
     * 写路径（更新、删除）读取旧值必须绕开缓存，避免业务钩子原地修改缓存中的实体引用，
     * 导致未提交数据或回滚后的脏数据残留在缓存中。
     * </p>
     *
     * @param id 主键值
     * @return 数据库中的实体对象，不存在时返回 null
     */
    private T queryByIdFromDb(K id) {
        if (id == null) {
            return null;
        }
        return getMapper().selectByPrimaryKey(id);
    }

    /**
     * 回填主键缓存
     * <p>
     * 存在活动事务时注册事务同步，提交后再写入缓存；无事务时立即写入。
     * </p>
     *
     * @param entities 待写入缓存的实体列表
     */
    private void cacheAfterCommit(List<T> entities) {
        if (CollUtil.isEmpty(entities)) {
            return;
        }
        Runnable writeCache = () -> entities.forEach(
            v -> CacheUtils.getInstance().cacheableSet(idCacheKey(v.getId()), v));
        if (TransactionSynchronizationManager.isActualTransactionActive() &&
            TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    writeCache.run();
                }
            });
            return;
        }
        writeCache.run();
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
     * @return
     */
    protected AbstractFullFeatureServiceTemplate<T, K, M> getInstance() {
        var r = (AbstractFullFeatureServiceTemplate<T, K, M>)AopContext.currentProxy();
        return r;
    }
}
