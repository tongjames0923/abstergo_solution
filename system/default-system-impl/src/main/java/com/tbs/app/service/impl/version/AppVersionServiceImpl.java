package com.tbs.app.service.impl.version;

import com.tbs.app.config.AppSettingProperty;
import com.tbs.app.service.DefaultAuditService;
import com.tbs.app.service.version.IAppPackageService;
import com.tbs.app.service.version.IAppVersionService;
import com.tbs.common.delegate.IDelegateInvoker;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.i18n.I18nUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.function.EnumUtil;
import com.tbs.lock.ILock;
import com.tbs.lock.util.LockUtil;
import com.tbs.oss.core.OssClient;
import com.tbs.oss.model.CopyObjectRequest;
import com.tbs.service.template.AbstractLogicDeleteFullFeatureServiceTemplate;
import com.tbs.service.template.IAuditService;
import com.tbs.shared.enums.AppVersionFlagEnum;
import com.tbs.shared.enums.AppVersionTypeEnum;
import com.tbs.shared.mapper.version.AppVersionMapper;
import com.tbs.shared.pojo.entity.version.AppPackageEntity;
import com.tbs.shared.pojo.entity.version.AppVersionEntity;
import com.tbs.sql.service.QueryEngine;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.*;
import java.util.stream.Collectors;

/**
 * 应用版本服务实现
 * <p>
 * 提供应用版本的基础 CRUD 与生命周期状态流转能力， 状态流转路径：DRAFT(0) -> PENDING(2) -> RELEASE(1) -> OFFLINE(-1) -> ARCHIVED(-3)， 其中 RELEASE
 * 可直接流转至 ROLLED_BACK(-2)。 逻辑删除以 ARCHIVED(-3) 作为终态。
 *
 * @author abstergo
 */
@Slf4j
public class AppVersionServiceImpl
    extends AbstractLogicDeleteFullFeatureServiceTemplate<AppVersionEntity, Long, AppVersionMapper>
    implements IAppVersionService {

    private static final IAuditService<AppVersionEntity, Long, Long> auditService = new DefaultAuditService<>();
    @Resource
    private AppVersionMapper appVersionMapper;
    @Resource
    private AppSettingProperty property;
    @Resource
    private IAppPackageService appPackageService;
    @Resource
    private OssClient ossClient;

    @Override
    protected Class<? extends IDelegateInvoker> pageVoBuildType() {
        return property.getMainDelegateInvokerImpl();
    }

    @Override
    protected AppVersionMapper getMapper() {
        return appVersionMapper;
    }

    @Override
    protected AppVersionEntity newEntity() {
        return new AppVersionEntity();
    }

    @Override
    protected Integer getFlagDeleted() {
        return AppVersionFlagEnum.ARCHIVED.getCode();
    }

    @Override
    protected AppVersionEntity handleInsertBeforeCommit(AppVersionEntity entity) throws FormattedRuntimeException {
        AssertUtil.isTrue(StrUtil.isEmpty(entity.getAppKey()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_APP_KEY_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(entity.getVersionCode() == null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_CODE_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(StrUtil.isEmpty(entity.getVersionName()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NAME_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(entity.getVersionType() == null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_TYPE_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!EnumUtil.isValidCode(AppVersionTypeEnum.class, entity.getVersionType()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_TYPE_INVALID)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(StrUtil.isEmpty(entity.getPlatform()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_PLATFORM_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();

        return super.handleInsertBeforeCommit(entity);
    }

    @Override
    protected List<AppVersionEntity> commitInsert(List<AppVersionEntity> entityList) {
        return entityList.stream().map(entity -> {
            ILock lock = acquireVersionCodeLock(entity.getAppKey(), entity.getPlatform(), entity.getVersionCode());
            validateDuplicateVersionCode(entity.getAppKey(), entity.getVersionCode(), entity.getPlatform(), null);
            try {
                entity.setFlag(AppVersionFlagEnum.DRAFT.getCode());
                getMapper().insert(entity);
            } finally {
                lock.unLock();
            }
            return entity;
        }).collect(Collectors.toList());
    }

    @Override
    protected AppVersionEntity compareAndUpdateValue(AppVersionEntity newOne, AppVersionEntity oldOne) {
        AssertUtil.isTrue(!AppVersionFlagEnum.DRAFT.getCode().equals(oldOne.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_ONLY_DRAFT_CAN_EDIT)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();

        if (StrUtil.isNotEmpty(newOne.getAppKey())) {
            oldOne.setAppKey(newOne.getAppKey());
        }
        if (StrUtil.isNotEmpty(newOne.getPlatform())) {
            oldOne.setPlatform(newOne.getPlatform());
        }
        if (newOne.getVersionCode() != null && !newOne.getVersionCode().equals(oldOne.getVersionCode())) {
            ILock lock = acquireVersionCodeLock(oldOne.getAppKey(), oldOne.getPlatform(), newOne.getVersionCode());
            try {
                validateDuplicateVersionCode(oldOne.getAppKey(), newOne.getVersionCode(), oldOne.getPlatform(),
                    oldOne.getId());
                oldOne.setVersionCode(newOne.getVersionCode());
            } finally {
                lock.unLock();
            }
        }
        if (StrUtil.isNotEmpty(newOne.getVersionName())) {
            oldOne.setVersionName(newOne.getVersionName());
        }
        if (newOne.getVersionType() != null) {
            AssertUtil.isTrue(!EnumUtil.isValidCode(AppVersionTypeEnum.class, newOne.getVersionType()))
                .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_TYPE_INVALID)
                .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
            oldOne.setVersionType(newOne.getVersionType());
        }
        if (newOne.getReleaseNote() != null) {
            oldOne.setReleaseNote(newOne.getReleaseNote());
        }
        if (newOne.getBuildInfo() != null) {
            oldOne.setBuildInfo(newOne.getBuildInfo());
        }
        return oldOne;
    }

    @Override
    protected AppVersionEntity handleDeleteBeforeCommit(AppVersionEntity entity) {
        AssertUtil.isTrue(!AppVersionFlagEnum.DRAFT.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_ONLY_DRAFT_CAN_DELETE)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        return super.handleDeleteBeforeCommit(entity);
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity submit(Long id) {
        AppVersionEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.DRAFT.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_DRAFT)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        entity.setFlag(AppVersionFlagEnum.PENDING.getCode());
        updateStatusAndEvictCache(entity);
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity release(Long id) {
        AppVersionEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.PENDING.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_PENDING)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();

        Date now = new Date();
        offlineOtherReleasedVersions(entity.getAppKey(), entity.getPlatform(), entity.getId(), now);
        entity.setFlag(AppVersionFlagEnum.RELEASE.getCode());
        entity.setReleaseTime(now);
        updateStatusAndEvictCache(entity);
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity offline(Long id) {
        AppVersionEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.RELEASE.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_RELEASE)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        entity.setFlag(AppVersionFlagEnum.OFFLINE.getCode());
        entity.setOfflineTime(new Date());
        updateStatusAndEvictCache(entity);
        return entity;
    }

    /**
     * 回滚版本（仅标记，不恢复旧版本）
     *
     * @param id 版本ID
     * @return 流转后的版本实体
     * @deprecated 自 1.8 起废弃，计划在下个大版本移除。使用 {@link #rollbackAndRestore(Long)}，新实现会将最近一个旧版本恢复为已发布
     */
    @Deprecated(since = "1.8", forRemoval = true)
    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity rollback(Long id) {
        AppVersionEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.RELEASE.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_RELEASE)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        entity.setFlag(AppVersionFlagEnum.ROLLED_BACK.getCode());
        updateStatusAndEvictCache(entity);
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity rollbackAndRestore(Long id) {
        AppVersionEntity current = getInstance().queryById(id);
        AssertUtil.isTrue(current == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.RELEASE.getCode().equals(current.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_RELEASE)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        AppVersionEntity latest = queryLatestReleased(current.getAppKey(), current.getPlatform());
        AssertUtil.isTrue(latest == null || !latest.getId().equals(current.getId()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_ROLLBACK_NOT_LATEST)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, current.getAppKey())
            .equal(AppVersionEntity::getPlatform, current.getPlatform())
            .lessThan(AppVersionEntity::getVersionCode, current.getVersionCode()).in(AppVersionEntity::getFlag,
                Arrays.asList(AppVersionFlagEnum.RELEASE.getCode(), AppVersionFlagEnum.OFFLINE.getCode(),
                    AppVersionFlagEnum.ROLLED_BACK.getCode())).andInclude(
                sub -> sub.equal(AppVersionEntity::getVersionType, AppVersionTypeEnum.RELEASE.getCode()).or()
                    .isNull(AppVersionEntity::getVersionType)).pour();
        qb.getOrderSupport().ifPresent(order -> order.orderByDesc(AppVersionEntity::getVersionCode));
        AppVersionEntity previous = qb.fetchOne();
        AssertUtil.isTrue(previous == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_ROLLBACK_NO_PREVIOUS)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        current.setFlag(AppVersionFlagEnum.ROLLED_BACK.getCode());
        updateStatusAndEvictCache(current);
        previous.setFlag(AppVersionFlagEnum.RELEASE.getCode());
        previous.setReleaseTime(new Date());
        previous.setOfflineTime(null);
        updateStatusAndEvictCache(previous);
        return current;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public AppVersionEntity archive(Long id) {
        AppVersionEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!AppVersionFlagEnum.OFFLINE.getCode().equals(entity.getFlag()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_STATUS_NOT_OFFLINE)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        entity.setFlag(AppVersionFlagEnum.ARCHIVED.getCode());
        updateStatusAndEvictCache(entity);
        return entity;
    }

    @Override
    public AppVersionEntity queryLatestReleased(String appKey, String platform) {
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, appKey).equal(AppVersionEntity::getPlatform, platform)
            .equal(AppVersionEntity::getFlag, AppVersionFlagEnum.RELEASE.getCode()).andInclude(
                sub -> sub.equal(AppVersionEntity::getVersionType, AppVersionTypeEnum.RELEASE.getCode()).or()
                    .isNull(AppVersionEntity::getVersionType)).pour();
        qb.getOrderSupport().ifPresent(order -> order.orderByDesc(AppVersionEntity::getVersionCode));
        return qb.fetchOne();
    }

    @Override
    public List<String> listAppKeys() {
        List<AppVersionEntity> versions = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query().where()
            .notEqual(AppVersionEntity::getFlag, AppVersionFlagEnum.ARCHIVED.getCode()).pour().fetch();
        return versions.stream().map(AppVersionEntity::getAppKey).filter(StrUtil::isNotEmpty).distinct().sorted()
            .collect(Collectors.toList());
    }

    /**
     * 基于已有版本复制新建
     * <p>
     * OSS 远程复制不在数据库事务内执行：先落库新版本取得 ID，再逐个复制对象并落库安装包； 任一步失败时按「安装包记录 → OSS 对象 → 新版本记录」顺序补偿，保证不留半成品。
     *
     * @param sourceId     来源版本ID
     * @param override     新版本字段覆盖值
     * @param copyPackages 是否复制安装包
     * @return 新建的版本实体
     */
    @Override
    public AppVersionEntity cloneVersion(Long sourceId, AppVersionEntity override, boolean copyPackages) {
        AppVersionEntity source = getInstance().queryById(sourceId);
        AssertUtil.isTrue(source == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(override == null).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        override.setId(null);
        override.setFlag(AppVersionFlagEnum.DRAFT.getCode());
        List<AppVersionEntity> saved = getInstance().save(override);
        AssertUtil.isTrue(saved.isEmpty()).i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        AppVersionEntity target = CollUtil.getFirst(saved);
        if (!copyPackages) {
            return target;
        }

        Map<String, String> copiedObjects = new LinkedHashMap<>();
        List<Long> savedPackageIds = new ArrayList<>();
        try {
            for (AppPackageEntity pkg : appPackageService.listByVersionId(sourceId)) {
                AppPackageEntity copy = new AppPackageEntity();
                copy.setVersionId(target.getId());
                copy.setBucketName(pkg.getBucketName());
                copy.setMd5(pkg.getMd5());
                copy.setDownloadUrl(pkg.getDownloadUrl());
                if (StrUtil.isNotEmpty(pkg.getObjectName())) {
                    String targetKey = buildCopiedObjectKey(target.getId(), pkg.getObjectName());
                    CopyObjectRequest.Builder builder = CopyObjectRequest.builder(pkg.getObjectName(), targetKey);
                    if (StrUtil.isNotEmpty(pkg.getBucketName())) {
                        builder.sourceBucketName(pkg.getBucketName()).targetBucketName(pkg.getBucketName());
                    }
                    ossClient.copyObject(builder.build());
                    copiedObjects.put(targetKey, pkg.getBucketName());
                    copy.setObjectName(targetKey);
                }
                AppPackageEntity savedPkg = CollUtil.getFirst(appPackageService.save(copy));
                if (savedPkg != null) {
                    savedPackageIds.add(savedPkg.getId());
                }
            }
        } catch (RuntimeException e) {
            log.error("复制安装包文件失败，sourceId={}, targetId={}", sourceId, target.getId(), e);
            cleanupFailedClone(target.getId(), savedPackageIds, copiedObjects);
            AssertUtil.throwError(() -> new FormattedRuntimeException(e,
                I18nUtil.get(com.tbs.app.constant.SystemI18nConstant.VERSION_CLONE_OSS_COPY_FAILED)).errorLevel(
                ErrorLevelEnum.BUSINESS_LOGIC_ERROR));
            return null;
        }
        return target;
    }

    /**
     * 复制失败时按依赖顺序清理半成品：安装包记录、OSS 对象、新版本记录
     *
     * @param targetId      新版本ID
     * @param packageIds    已落库的安装包ID
     * @param copiedObjects 已复制的 OSS 对象（key → bucket）
     */
    private void cleanupFailedClone(Long targetId, List<Long> packageIds, Map<String, String> copiedObjects) {
        packageIds.forEach(packageId -> {
            try {
                appPackageService.deleteById(packageId);
            } catch (RuntimeException cleanupError) {
                log.warn("清理复制失败的安装包记录失败，packageId={}", packageId, cleanupError);
            }
        });
        copiedObjects.forEach((key, bucket) -> {
            try {
                ossClient.deleteObject(bucket, key);
            } catch (RuntimeException cleanupError) {
                log.warn("清理复制失败的安装包对象失败，key={}", key, cleanupError);
            }
        });
        try {
            getMapper().deleteByPrimaryKey(targetId);
            evictIdCacheAfterCommit(targetId);
        } catch (RuntimeException cleanupError) {
            log.warn("清理复制失败的版本记录失败，versionId={}", targetId, cleanupError);
        }
    }

    /**
     * 生成复制后的对象 key，保证新版本与源版本文件互不共享
     *
     * @param versionId 新版本ID
     * @param sourceKey 源对象 key
     * @return 新对象 key
     */
    private String buildCopiedObjectKey(Long versionId, String sourceKey) {
        String fileName = sourceKey.contains("/") ? sourceKey.substring(sourceKey.lastIndexOf('/') + 1) : sourceKey;
        return "app-package/" + versionId + "/" + UUID.randomUUID().toString().replace("-", "") + "_" + fileName;
    }

    /**
     * 获取版本号写入锁，保证同一应用+平台+版本号下判存与写入的原子性
     *
     * @param appKey      应用标识
     * @param platform    平台标识
     * @param versionCode 内部版本号
     * @return 已持有的锁
     */
    private ILock acquireVersionCodeLock(String appKey, String platform, Long versionCode) {
        String lockKey = "app-version:code:" + appKey + ":" + platform + ":" + versionCode;
        ILock lock = LockUtil.getInstance().getLockerByStr(lockKey);
        AssertUtil.isTrue(!lock.tryLock(Duration.ofSeconds(10)))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_CODE_LOCK_BUSY)
            .errorLevel(ErrorLevelEnum.BUSINESS_LOGIC_ERROR).throwIt();
        return lock;
    }

    /**
     * 状态流转落库并失效主键缓存
     * <p>
     * 状态流转不能走 save 模板：compareAndUpdateValue 仅允许 DRAFT 编辑且不合并状态与时间字段。
     * 因此直写 Mapper 并补审计字段，在事务提交后失效该主键缓存，保证后续 queryById 读到最新状态。
     * </p>
     *
     * @param entity 已设置新状态的实体
     */
    private void updateStatusAndEvictCache(AppVersionEntity entity) {
        auditService.onUpdate(entity);
        getMapper().updateByPrimaryKey(entity);
        evictIdCacheAfterCommit(entity.getId());
    }

    /**
     * 发布新版本时，将同应用同平台下其他已发布版本置为下线
     *
     * @param appKey      应用标识
     * @param platform    平台标识
     * @param excludeId   当前发布版本ID（排除自身）
     * @param offlineTime 下线时间
     */
    private void offlineOtherReleasedVersions(String appKey, String platform, Long excludeId, Date offlineTime) {
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, appKey).equal(AppVersionEntity::getPlatform, platform)
            .equal(AppVersionEntity::getFlag, AppVersionFlagEnum.RELEASE.getCode())
            .notEqual(AppVersionEntity::getId, excludeId).pour();
        for (AppVersionEntity released : qb.fetch()) {
            released.setFlag(AppVersionFlagEnum.OFFLINE.getCode());
            released.setOfflineTime(offlineTime);
            updateStatusAndEvictCache(released);
        }
    }

    /**
     * 校验同一应用+平台下版本号是否重复
     *
     * @param appKey      应用标识
     * @param versionCode 内部版本号
     * @param platform    平台标识
     * @param excludeId   排除的版本ID（编辑场景排除自身）
     */
    private void validateDuplicateVersionCode(String appKey, Long versionCode, String platform, Long excludeId) {
        var existing = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query().where()
            .equal(AppVersionEntity::getAppKey, appKey).equal(AppVersionEntity::getVersionCode, versionCode)
            .equal(AppVersionEntity::getPlatform, platform)
            .notEqual(AppVersionEntity::getFlag, AppVersionFlagEnum.ARCHIVED.getCode()).pour().fetchOne();
        AssertUtil.isTrue(existing != null && !existing.getId().equals(excludeId))
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_CODE_DUPLICATE).params(appKey, versionCode, platform)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
    }

    @Override
    protected Optional<IAuditService<AppVersionEntity, Long, ?>> getAuditServiceSupport() {
        return Optional.of(auditService);
    }
}
