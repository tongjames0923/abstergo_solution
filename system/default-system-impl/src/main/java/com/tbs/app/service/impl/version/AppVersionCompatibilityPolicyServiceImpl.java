package com.tbs.app.service.impl.version;

import com.tbs.app.config.AppSettingProperty;
import com.tbs.app.service.DefaultAuditService;
import com.tbs.app.service.version.IAppPackageService;
import com.tbs.app.service.version.IAppVersionCompatibilityPolicyService;
import com.tbs.app.service.version.IAppVersionService;
import com.tbs.app.vo.AppPrereleaseUpdateVO;
import com.tbs.app.vo.AppVersionUpdateCheckVO;
import com.tbs.common.delegate.IDelegateInvoker;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.exception.FormattedRuntimeException;
import com.tbs.common.util.base.StrUtil;
import com.tbs.common.util.framework.SpringUtil;
import com.tbs.common.util.function.EnumUtil;
import com.tbs.oss.core.OssClient;
import com.tbs.service.template.AbstractPhysicDeleteFullFeatureServiceTemplate;
import com.tbs.service.template.IAuditService;
import com.tbs.shared.enums.AppVersionCompatibilityActionEnum;
import com.tbs.shared.enums.AppVersionFlagEnum;
import com.tbs.shared.enums.AppVersionTypeEnum;
import com.tbs.shared.enums.CommonFlagEnum;
import com.tbs.shared.mapper.version.AppVersionComptMapper;
import com.tbs.shared.pojo.entity.version.AppPackageEntity;
import com.tbs.shared.pojo.entity.version.AppVersionCompatibilityPolicyEntity;
import com.tbs.shared.pojo.entity.version.AppVersionEntity;
import com.tbs.sql.service.QueryEngine;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;

/**
 * 应用版本兼容策略服务实现
 * <p>
 * 提供跨应用版本兼容策略的维护与评估能力：
 * 源应用发布新版本后可通过策略对目标应用提出最低版本要求，
 * 目标应用客户端通过升级检查获得更新要求（强制更新/推荐更新/仅提示）
 *
 * @author abstergo
 */
@Slf4j
public class AppVersionCompatibilityPolicyServiceImpl extends
    AbstractPhysicDeleteFullFeatureServiceTemplate<AppVersionCompatibilityPolicyEntity, Long, AppVersionComptMapper>
    implements IAppVersionCompatibilityPolicyService {

    @Resource
    private AppVersionComptMapper appVersionComptMapper;

    @Resource
    private AppSettingProperty property;

    @Resource
    private OssClient ossClient;

    @Resource
    private IAppPackageService appPackageService;

    @Override
    protected Class<? extends IDelegateInvoker> pageVoBuildType() {
        return property.getMainDelegateInvokerImpl();
    }

    @Override
    protected AppVersionComptMapper getMapper() {
        return appVersionComptMapper;
    }

    @Override
    protected AppVersionCompatibilityPolicyEntity newEntity() {
        return new AppVersionCompatibilityPolicyEntity();
    }

    @Override
    protected AppVersionCompatibilityPolicyEntity handleInsertBeforeCommit(AppVersionCompatibilityPolicyEntity entity)
        throws FormattedRuntimeException {
        AssertUtil.isTrue(StrUtil.isEmpty(entity.getSourceAppKey()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_SOURCE_APP_KEY_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(StrUtil.isEmpty(entity.getTargetAppKey()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_TARGET_APP_KEY_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(entity.getMinCompatVersion() == null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_MIN_COMPAT_VERSION_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(entity.getAction() == null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_ACTION_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        AssertUtil.isTrue(!EnumUtil.isValidCode(AppVersionCompatibilityActionEnum.class, entity.getAction()))
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_ACTION_INVALID)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        validateAppRegistered(entity.getSourceAppKey(), "policy.source.app.not.exists");
        validateAppRegistered(entity.getTargetAppKey(), "policy.target.app.not.exists");
        validateNotDuplicate(entity, null);
        entity.setFlag(CommonFlagEnum.ACTIVE.getCode());
        return super.handleInsertBeforeCommit(entity);
    }

    @Override
    protected AppVersionCompatibilityPolicyEntity compareAndUpdateValue(AppVersionCompatibilityPolicyEntity newOne,
        AppVersionCompatibilityPolicyEntity oldOne) {
        if (StrUtil.isNotEmpty(newOne.getSourceAppKey())) {
            validateAppRegistered(newOne.getSourceAppKey(), "policy.source.app.not.exists");
            oldOne.setSourceAppKey(newOne.getSourceAppKey());
        }
        if (newOne.getSourceVersionCode() != null) {
            oldOne.setSourceVersionCode(newOne.getSourceVersionCode());
        }
        if (StrUtil.isNotEmpty(newOne.getSourcePlatform())) {
            oldOne.setSourcePlatform(newOne.getSourcePlatform());
        }
        if (StrUtil.isNotEmpty(newOne.getTargetAppKey())) {
            validateAppRegistered(newOne.getTargetAppKey(), "policy.target.app.not.exists");
            oldOne.setTargetAppKey(newOne.getTargetAppKey());
        }
        if (StrUtil.isNotEmpty(newOne.getTargetPlatform())) {
            oldOne.setTargetPlatform(newOne.getTargetPlatform());
        }
        if (newOne.getMinCompatVersion() != null) {
            oldOne.setMinCompatVersion(newOne.getMinCompatVersion());
        }
        if (newOne.getAction() != null) {
            AssertUtil.isTrue(!EnumUtil.isValidCode(AppVersionCompatibilityActionEnum.class, newOne.getAction()))
                .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_ACTION_INVALID).errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
            oldOne.setAction(newOne.getAction());
        }
        validateNotDuplicate(oldOne, oldOne.getId());
        return oldOne;
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void enablePolicy(Long id) {
        AppVersionCompatibilityPolicyEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        entity.setFlag(CommonFlagEnum.ACTIVE.getCode());
        getMapper().updateByPrimaryKey(entity);
        evictIdCacheAfterCommit(entity.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    @Override
    public void disablePolicy(Long id) {
        AppVersionCompatibilityPolicyEntity entity = getInstance().queryById(id);
        AssertUtil.isTrue(entity == null).i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_NOT_EXISTS)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        entity.setFlag(CommonFlagEnum.INACTIVE.getCode());
        getMapper().updateByPrimaryKey(entity);
        evictIdCacheAfterCommit(entity.getId());
    }

    @Override
    public AppVersionUpdateCheckVO evaluateCompatibility(String appKey, String platform, Long currentVersionCode) {
        AssertUtil.isTrue(StrUtil.isEmpty(appKey) || StrUtil.isEmpty(platform) || currentVersionCode == null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.VERSION_CHECK_PARAM_REQUIRED)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();

        IAppVersionService versionService = SpringUtil.getBean(IAppVersionService.class);
        AppVersionEntity latest = versionService.queryLatestReleased(appKey, platform);

        boolean needUpdate = latest != null && currentVersionCode < latest.getVersionCode();
        Integer strongestAction = null;

        if (needUpdate) {
            List<AppVersionCompatibilityPolicyEntity> policies =
                QueryEngine.getEntityQueryWrapper(new AppVersionCompatibilityPolicyEntity()).query().where()
                    .equal(AppVersionCompatibilityPolicyEntity::getTargetAppKey, appKey)
                    .equal(AppVersionCompatibilityPolicyEntity::getFlag, CommonFlagEnum.ACTIVE.getCode())
                    .pour().fetch();

            for (AppVersionCompatibilityPolicyEntity policy : policies) {
                if (StrUtil.isNotEmpty(policy.getTargetPlatform())
                    && !policy.getTargetPlatform().equals(platform)) {
                    continue;
                }
                if (policy.getSourceVersionCode() != null) {
                    AppVersionEntity sourceLatest = queryLatestSourceReleased(versionService,
                        policy.getSourceAppKey(), policy.getSourcePlatform());
                    if (sourceLatest == null || sourceLatest.getVersionCode() < policy.getSourceVersionCode()) {
                        continue;
                    }
                }
                if (currentVersionCode < policy.getMinCompatVersion()) {
                    if (strongestAction == null || policy.getAction() < strongestAction) {
                        strongestAction = policy.getAction();
                    }
                }
            }
        }

        AppVersionUpdateCheckVO vo = new AppVersionUpdateCheckVO();
        vo.setNeedUpdate(needUpdate);
        vo.setAction(strongestAction);
        AppVersionEntity currentVersion = queryDeprecatedVersion(appKey, platform, currentVersionCode);
        vo.setCurrentVersionDeprecated(currentVersion != null);
        if (currentVersion != null) {
            vo.setCurrentVersionFlag(currentVersion.getFlag());
            vo.setCurrentVersionName(currentVersion.getVersionName());
        }
        if (latest != null) {
            vo.setLatestVersionCode(latest.getVersionCode());
            vo.setLatestVersionName(latest.getVersionName());
            vo.setVersionType(latest.getVersionType());
            vo.setReleaseNote(latest.getReleaseNote());
            if (needUpdate) {
                vo.setDownloadUrls(resolveDownloadUrl(latest.getId()));
            }
        }
        AppVersionEntity prerelease = queryLatestPrereleased(appKey, platform);
        if (prerelease != null) {
            AppPrereleaseUpdateVO pre = new AppPrereleaseUpdateVO();
            pre.setNeedUpdate(currentVersionCode != null && currentVersionCode < prerelease.getVersionCode());
            pre.setVersionType(prerelease.getVersionType());
            pre.setVersionCode(prerelease.getVersionCode());
            pre.setVersionName(prerelease.getVersionName());
            pre.setReleaseNote(prerelease.getReleaseNote());
            pre.setDownloadUrls(resolveDownloadUrl(prerelease.getId()));
            vo.setPrereleaseUpdate(pre);
        }
        return vo;
    }

    /**
     * 查询源应用最新已发布正式版本，源平台为空时表示不限平台，取所有平台中版本号最大的一条
     *
     * @param versionService 版本服务
     * @param sourceAppKey   源应用标识
     * @param sourcePlatform 源平台标识，为空表示不限平台
     * @return 源应用最新已发布正式版本，不存在时返回null
     */
    private AppVersionEntity queryLatestSourceReleased(IAppVersionService versionService,
        String sourceAppKey, String sourcePlatform) {
        if (StrUtil.isNotEmpty(sourcePlatform)) {
            return versionService.queryLatestReleased(sourceAppKey, sourcePlatform);
        }
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, sourceAppKey)
            .equal(AppVersionEntity::getFlag, AppVersionFlagEnum.RELEASE.getCode())
            .andInclude(sub -> sub
                .equal(AppVersionEntity::getVersionType, AppVersionTypeEnum.RELEASE.getCode())
                .or().isNull(AppVersionEntity::getVersionType)).pour();
        qb.getOrderSupport().ifPresent(order -> order.orderByDesc(AppVersionEntity::getVersionCode));
        return qb.fetchOne();
    }

    /**
     * 查询客户端当前版本是否已下线或已回滚
     *
     * @param appKey           应用标识
     * @param platform         平台标识
     * @param currentVersionCode 客户端当前版本号
     * @return 已废弃的版本记录，不存在时返回null
     */
    private AppVersionEntity queryDeprecatedVersion(String appKey, String platform, Long currentVersionCode) {
        if (currentVersionCode == null) {
            return null;
        }
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, appKey)
            .equal(AppVersionEntity::getPlatform, platform)
            .equal(AppVersionEntity::getVersionCode, currentVersionCode)
            .in(AppVersionEntity::getFlag, Arrays.asList(AppVersionFlagEnum.OFFLINE.getCode(),
                AppVersionFlagEnum.ROLLED_BACK.getCode())).pour();
        return qb.fetchOne();
    }

    /**
     * 查询指定应用与平台下最新已发布的非正式版本
     *
     * @param appKey   应用标识
     * @param platform 平台标识
     * @return 最新非正式版本，不存在时返回null
     */
    private AppVersionEntity queryLatestPrereleased(String appKey, String platform) {
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, appKey)
            .equal(AppVersionEntity::getPlatform, platform)
            .equal(AppVersionEntity::getFlag, AppVersionFlagEnum.RELEASE.getCode())
            .in(AppVersionEntity::getVersionType, Arrays.asList(AppVersionTypeEnum.ALPHA.getCode(),
                AppVersionTypeEnum.BETA.getCode(), AppVersionTypeEnum.RC.getCode())).pour();
        qb.getOrderSupport().ifPresent(order -> order.orderByDesc(AppVersionEntity::getVersionCode));
        return qb.fetchOne();
    }

    /**
     * 解析版本安装包的下载地址
     * <p>
     * 优先使用外部托管的直接下载链接；若安装包存储于 OSS，则生成有效期 24 小时的预签名 URL； 无安装包或解析失败时返回 null
     *
     * @param versionId 应用版本ID
     * @return 下载地址，无法解析时为 null
     */
    private List<String> resolveDownloadUrl(Long versionId) {
        if (versionId == null) {
            return Collections.emptyList();
        }
        List<AppPackageEntity> packages = appPackageService.listByVersionId(versionId);
        List<String> urls = new LinkedList<>();
        for (AppPackageEntity pkg : packages) {
            if (StrUtil.isNotEmpty(pkg.getDownloadUrl())) {
                urls.add(pkg.getDownloadUrl());
            }
            if (StrUtil.isNotEmpty(pkg.getObjectName())) {
                try {
                    urls.add(ossClient.generatePresignedUrl(pkg.getObjectName(), 86400));
                } catch (Exception e) {
                    log.warn("生成安装包预签名URL失败，objectName={}: {}", pkg.getObjectName(), e.getMessage());
                }
            }
        }
        return urls;
    }

    /**
     * 校验应用标识已有登记版本
     * <p>
     * 兼容限制只能作用于已登记版本的应用，防止绕过前端下拉选择提交不存在的应用
     *
     * @param appKey  应用标识
     * @param i18nKey 校验失败时的国际化消息 key
     */
    private void validateAppRegistered(String appKey, String i18nKey) {
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionEntity()).query();
        qb.where().equal(AppVersionEntity::getAppKey, appKey)
            .notEqual(AppVersionEntity::getFlag, AppVersionFlagEnum.ARCHIVED.getCode()).pour();
        AssertUtil.isTrue(qb.fetchOne() == null).i18n(i18nKey)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
    }

    /**
     * 校验兼容策略业务键未重复，业务键为源应用/源版本/源平台 + 目标应用/目标平台
     *
     * @param entity    待保存策略
     * @param excludeId 编辑场景排除自身的策略ID
     */
    private void validateNotDuplicate(AppVersionCompatibilityPolicyEntity entity, Long excludeId) {
        var qb = QueryEngine.getEntityQueryWrapper(new AppVersionCompatibilityPolicyEntity()).query();
        var where = qb.where()
            .equal(AppVersionCompatibilityPolicyEntity::getSourceAppKey, entity.getSourceAppKey())
            .equal(AppVersionCompatibilityPolicyEntity::getTargetAppKey, entity.getTargetAppKey());
        if (entity.getSourceVersionCode() == null) {
            where.isNull(AppVersionCompatibilityPolicyEntity::getSourceVersionCode);
        } else {
            where.equal(AppVersionCompatibilityPolicyEntity::getSourceVersionCode, entity.getSourceVersionCode());
        }
        if (StrUtil.isEmpty(entity.getSourcePlatform())) {
            where.isNull(AppVersionCompatibilityPolicyEntity::getSourcePlatform);
        } else {
            where.equal(AppVersionCompatibilityPolicyEntity::getSourcePlatform, entity.getSourcePlatform());
        }
        if (StrUtil.isEmpty(entity.getTargetPlatform())) {
            where.isNull(AppVersionCompatibilityPolicyEntity::getTargetPlatform);
        } else {
            where.equal(AppVersionCompatibilityPolicyEntity::getTargetPlatform, entity.getTargetPlatform());
        }
        if (excludeId != null) {
            where.notEqual(AppVersionCompatibilityPolicyEntity::getId, excludeId);
        }
        where.pour();
        AssertUtil.isTrue(qb.fetchOne() != null)
            .i18n(com.tbs.app.constant.SystemI18nConstant.POLICY_DUPLICATE)
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
    }

    private static final IAuditService<AppVersionCompatibilityPolicyEntity, Long, Long> auditService =
        new DefaultAuditService<>();

    @Override
    protected Optional<IAuditService<AppVersionCompatibilityPolicyEntity, Long, ?>> getAuditServiceSupport() {
        return Optional.of(auditService);
    }
}
