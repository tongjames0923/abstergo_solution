# Shared 模块 - 共享组件库

## 模块概述

Shared 模块（`com.tbs:shared`）是平台的核心共享组件库（Java 21），提供系统级实体、枚举、查询条件、校验框架与 Mapper 契约。模块本身**不含业务逻辑**，业务模块（system/logging/dic/view-route 等）的实体与 Mapper 均落地于此。通用服务模板、实体契约接口、树服务契约与 CRUD i18n 已迁至 `com.tbs:service-template`。

| 子模块 | 职责 | 核心依赖 |
|--------|------|----------|
| `shared-pojo` | 数据契约层：系统实体、枚举、查询条件、序列化器、SQL 拦截器（实现 service-template 的实体契约） | `com.tbs:sql-api`、`com.tbs:service-template` |
| `shared-api` | Mapper 契约、校验注解与共享自动装配 | `shared-pojo`、`com.tbs:tree-api` |

父 POM 统一引入 `spring-boot-starter-validation`（校验框架基础）。

## 模块结构

```
shared/
├── shared-pojo/
│   └── com.tbs.shared/
│       ├── annotations/        # @LogicDeleteEntity（包名为复数 annotations）
│       ├── constant/           # CommonConstant
│       ├── enums/              # 12 个业务枚举
│       ├── pojo/               # 实体契约实现与部门归属接口（实体契约本身已迁至 service-template）
│       │   ├── criteria/       # 9 个查询条件类
│       │   ├── entity/         # 系统实体（12）+ entity.version（3）+ entity.view（5）
│       │   └── model/          # ClassBaseQueryCriteria + view 视图模型
│       ├── serialize/          # OrderedModelSerializer / OrderedModelDeserializer
│       └── util/               # SqlLogicDeleteIntercepter
└── shared-api/
    └── com.tbs.shared/
        ├── annotation/         # @EnableSharedLibBean
        ├── config/             # SharedAutoRegister / SharedEntityConfig
        ├── constant/           # CommonConstant 等共享常量
        ├── interfaces/
        │   ├── annoation/      # @UserNameValid / @PasswordValid（包名拼写如此）
        │   └── constraint/     # 校验器契约与实现
        ├── mapper/             # 19 个 Mapper + mapper.version（3）+ mapper.view（5）
        └── resources/          # messages-shared*.properties（通用 CRUD key 已迁至 service-template）
```

## 启用方式

```java
@SpringBootApplication
@EnableSharedLibBean   // = @EnableCommonPack + @Import(SharedAutoRegister)
public class Application { ... }
```

- `SharedAutoRegister`：扫描 `com.tbs.shared` 包，注册 `Feature.SHARED`；
- `SharedEntityConfig`：`@MapperScan("com.tbs.shared.mapper")`（含 version/view 子包）+ 注册 `messages-shared` i18n 资源提供者；通用 CRUD 文案已迁至 service-template 的 `messages-service-template`，实体包由各服务的 `jkit.sql.auto.packages` 配置。

> 注意：`entity.version` 包（App 版本三实体）原先**不在**默认实体扫描范围内，现已在 app 的 `jkit.sql.auto.packages` 中补齐；`shared-api` 无 `spring.factories`，必须注解启用。

## shared-pojo：契约与数据模型

### 契约接口体系

`IIdentifiable`、`IFlagable`、`IBaseEntity`、审计接口与 `ICustomDataScopeEntity` 已迁至 `com.tbs:service-template` 的 `com.tbs.service.template.entity` 包；`shared-pojo` 中的系统实体改为实现这些接口。`IDeptBelongEntity<K>`（deptId：部门归属）仍保留在本模块。

**要点**：`IBaseEntity` 仅含 id 与 flag，**不含时间审计字段**——审计字段按需实现对应接口（如 `SystemUserEntity` 实现 `ICommonCreateAuditable` + `ICommonUpdateAuditable`）。实体间共享行为一律用接口表达，**不得引入带字段的实体基类**（历史上的 `BaseEntity` 已删除；DSL 无法引用继承字段，详见 03 分册 3.2 第 9 条）。

### @LogicDeleteEntity 与 SQL 拦截器

```java
@LogicDeleteEntity(
    activeFlagValues = {1, 2, 0},   // 视为"存活"的 flag 值集合（默认 {1}）
    filedName = "flag",             // 标志字段名（默认 flag，空时回退反射读取字段映射列名）
    onNullIsDeleted = true          // flag 为 null 时是否视作已删除（默认 true）
)
```

`SqlLogicDeleteIntercepter`（实现 sql 模块 `SqlComposeInterceptor`，按实体类缓存条件）：为标注实体的查询自动追加 `flag IN (activeFlagValues)`（`onNullIsDeleted=false` 时追加 `OR flag IS NULL`），实现逻辑删除过滤。本模块不将其注册为 Bean，由 sql 框架配置接入。

### 状态枚举（12 个）

实现 common 的 `BaseEnum<String>`（code=数字标志，value=中文描述）。**注意两套枚举的 flag 语义不同**：

| 枚举 | 语义 |
|------|------|
| `CommonFlagEnum` | 通用：ACTIVE=1 / INACTIVE=-1 / DELETED=0 |
| `SystemUserStatusEnum` | 用户：ACTIVE=1 / LOCKED=2 / INACTIVE=0 / DELETE=-1（`SystemUserEntity` 的 `activeFlagValues={1,2,0}` 与之对应） |
| `CommonConstant` | FLAG_ON=1 / FLAG_OFF=0 |

其余：`SystemRoleTypeEnum`、`SystemDataScopeEnum`、`SystemRoleFlagEnum`、`SystemCompanyFlagEnum`、`SystemDepartmentFlagEnum`、`SystemTokenFlagEnum`（登录信息）、`DynamicFormConfigFlagEnum`、`AppVersionFlagEnum`、`AppVersionTypeEnum`、`AppVersionCompatibilityActionEnum`（版本兼容动作）。

### 实体清单（26 个）

| 分组 | 实体 |
|------|------|
| 系统管理（`entity/`） | `SystemUserEntity`（sys_user，雪花 ID、逻辑删除 activeFlagValues={1,2,0}、deptId）、`SystemRoleEntity`、`SystemRoleGroupEntity`、`SystemRoleGroupRelationEntity`、`SystemRoleGroupUserRelationEntity`、`SystemCompanyEntity`、`SystemDepartmentEntity`、`SystemUserDepartmentRelationEntity`、`SystemTokenEntity`、`SystemLoginInfoEntity`、`SystemOperateRecordEntity`（logging 模块存储表）、`SystemGenericApiEntity` |
| 前端动态路由（`entity/`） | `ViewRouteConfigrationEntity` / `ViewRouteMetaEntity` / `ViewRouteRoleEntity` / `ViewRouteVersionEntity` |
| 应用版本（`entity/version/`） | `AppVersionEntity` / `AppPackageEntity` / `AppVersionCompatibilityPolicyEntity` |
| 动态视图（`entity/view/`） | `DynamicFormConfigrationEntity` / `FormFieldConfigrationEntity` / `FormFieldRelationEntity` / `PropertyRelationEntity` / `PropertyValueEntity` |
| 事件编排（`entity/event/`） | `SystemEventSubscriptionEntity`（sys_event_subscription：reporterId/eventCode/triggerId/ruleCode/sortOrder/enabled）、`SystemEventActionEntity`（sys_event_action：reporterId/eventCode/actionId/actionName/paramJson/sortOrder/enabled） |

> 用户-部门为多对多（`SystemUserDepartmentRelationEntity`），角色经"角色组"关联（`SystemRoleGroup*`）；**不存在**用户-角色直连关系表或用户-公司关系表。事件编排两表均使用 `flag` 逻辑删除 + `enabled` 业务状态双字段，`@Table(indexes=...)` 声明 `(reporter_id,event_code,sort_order)` 复合索引及 `enabled` / `flag` 单列索引，DDL 见 `etc/sql_file/sys_event_subscription.sql` 与 `sys_event_action.sql`。

### 查询条件（criteria，12 个）

- 基类 `ClassBaseQueryCriteria<T>`：按泛型实体类推导 SQL 资源路径（`sql/{EntitySimpleName}.sql`，前后缀可覆盖），设置实体类到查询模型；
- 业务条件：`CommonSystemUserQueryCriteria`、`CommonSystemRoleQueryCriteria`、`CommonSystemRoleGroupCriteria`、`CommonSystemCompanyQueryCriteria`、`CommonSystemDepartmentQueryCriteria`、`CommonTokenQueryCriteria`、`CommonGenericApiCriteria`、`AppVersionCriteria`、`AppVersionCompatibilityPolicyCriteria`、`AppPackageCriteria`、`EventSubscriptionCriteria`、`EventActionCriteria`（后两者按 reporterId / eventCode / triggerId 或 actionId / enabled 过滤，支持创建时间排序）。

### 序列化器（serialize）

针对 sql 模块排序模型 `OrderedModel` 的 Jackson 双向转换：序列化为小写排序名（如 `desc`）；反序列化兼容纯字符串（`"DESC"`）与对象（`{"ordered":"DESC"}` / `{"order":"DESC"}`）两种形态。`OrderedModelSerializer` 为 `@Component`，反序列化器需宿主按需注册到 ObjectMapper。

## shared-api：Mapper 与校验能力

服务模板、实体契约接口、树结构服务契约与 CRUD i18n 常量已迁至 `com.tbs:service-template`，使用方式见 `service-template/README.md`。本模块现在保留 Mapper 契约与校验能力。

### Mapper 清单（29 个）

均继承 `IFrameworkMapper<E, K>`（sql 模块：`GenericMapper` 通用 CRUD + `SmartQueryMapper` 条件查询），`@Repository` 标注：

- **系统（15）**：SystemUser / SystemRole / SystemRoleGroup / SystemRoleGroupRelation / SystemRoleGroupUserRelation / SystemCompany / SystemDepartment / SystemUserDepartmentRelation（含 `queryDepartmentUsers` / `queryUserDepartmentRelation` 自定义 SQL）/ SystemToken / SystemOperate / SystemGenericApi / LoginInfo
- **动态路由（4）**：ViewRouteConfigration / ViewRouteMeta / ViewRouteRole / ViewRouteVersion
- **应用版本（3）**：AppVersion / AppVersionCompt / AppVersionPackage
- **动态视图（5）**：FormConfig / FormFieldRelation / PropertyRelation / PropertyValue / RoleGroupUserRelation
- **事件编排（2）**：`EventSubscriptionMapper` / `EventActionMapper`（`mapper/event/` 包，供 system 模块服务与 app 模块持久化订阅仓库使用）

## 校验框架（shared-api）

| 组件 | 说明 |
|------|------|
| `@UserNameValid` / `@PasswordValid` | JSR-303 `@Constraint` 注解（**包名拼写为 `interfaces.annoation`**），标注于字段/参数，默认消息"用户名格式错误"/"密码格式错误" |
| `UserNameValidator` / `PasswordValidator` | `ConstraintValidator` 实现，`@Resource` 注入 `IUserNamePasswordValidator` Bean 委托校验 |
| `IUserNamePasswordValidator` | 校验策略接口（validateUserName / validatePassword），注册不同实现即可全局切换规则 |
| `SimpleUserValidator` | 默认严格规则：用户名 `^[a-zA-Z0-9_]{6,16}$`；密码强正则（含数字/小写/大写/特殊字符，8-20 位） |
| `NoUserNameAndPasswordValidator` | 放行规则：非空即通过 |

```java
// 切换为宽松校验：注册放行实现即可
@Bean
public IUserNamePasswordValidator userValidator() {
    return new NoUserNameAndPasswordValidator();
}
```

## 国际化

`SharedI18nConstant` 收拢 6 个 CRUD 校验 key（`{0}` 占位符），中英文资源随 `SharedEntityConfig` 自动注册：

| key | 说明 |
|-----|------|
| `crud.delete.id.empty` | 空 Id 无法被删除 |
| `crud.save.entity.empty` | 空对象无法被保存 |
| `crud.save.entity.not.exists` | 实体数据不存在，无法保存 |
| `crud.update.entity.not.exists` | 实体数据不存在，无法更新 |
| `crud.delete.entity.not.exists` | 需要删除的实体Id{0} 不存在 |
| `crud.audit.entity.not.exists` | 实体数据不存在，无法处理审计 |

## 扩展开发

### 基于模板构建业务服务（以逻辑删除为例）

> 模板类位于 `com.tbs:service-template` 模块，业务模块需依赖 `service-template`（`shared` 自身仅保留实体/Mapper/校验/常量）。

```java
@Service
public class DemoService
    extends AbstractLogicDeleteFullFeatureServiceTemplate<DemoEntity, Long, DemoMapper> {

    @Resource
    private DemoMapper demoMapper;

    @Override
    protected DemoMapper getMapper() { return demoMapper; }

    @Override
    protected DemoEntity newEntity() { return new DemoEntity(); }

    @Override
    protected Integer getFlagDeleted() { return -1; }   // 逻辑删除标志

    @Override
    protected Class<? extends IDelegateInvoker> pageVoBuildType() {
        return SimpleDelegateInvoker.class;             // 分页异步并行构建
    }

    @Override
    protected DemoEntity handleInsertBeforeCommit(DemoEntity entity) {
        // 入库前校验/默认值处理；模板在事务内完成审计、插入与提交后缓存处理
        return super.handleInsertBeforeCommit(entity);
    }

    @Override
    protected DemoEntity handleUpdateBeforeCommit(DemoEntity entity) {
        // 合并旧值之后、提交更新之前的校验/默认值处理
        return super.handleUpdateBeforeCommit(entity);
    }

    @Override
    protected DemoEntity compareAndUpdateValue(DemoEntity newOne, DemoEntity oldOne) {
        // 合并策略：新值非空字段覆盖旧值
        return oldOne;
    }
}
```

> **注意**：本模块不提供 Controller 模板（无 `AbstractCrudController`），Web 层由 `web-result-api` 等 web 子模块与应用自行实现，注入 `IServiceTemplate` 即可。

### 自定义审计

```java
@Service
public class DemoAuditService extends AbstractAuditService<DemoEntity, Long, Long> {
    @Override
    public Long getCurrentUserId() {
        return CurrentUserHolder.getUserId();   // 接入登录态
    }
}
// DemoService 覆写 getAuditServiceSupport() 返回 Optional.of(auditService)
```

## 使用注意事项

1. **宿主必须开启 AOP 代理暴露**：service-template 的服务模板经 `AopContext.currentProxy()` 自调用以保证事务生效，启动类需 `@EnableAspectJAutoProxy(exposeProxy = true)`（平台各服务已默认开启）
2. **`IBaseEntity` 不含审计字段**：该接口已迁至 service-template；需要审计的实体请实现 `ICommonAuditableEntity` / `ICommonDeleteAuditable` 等；共享行为用接口，不抽带字段的实体基类
3. **两套 flag 语义不一致**：通用 `CommonFlagEnum`（DELETED=0）与用户状态 `SystemUserStatusEnum`（DELETE=-1）相反，跨实体比较 flag 时以实体 `@LogicDeleteEntity` 注解为准
4. **`entity.version` 原先未被默认实体扫描覆盖**：现已在 app 的 `jkit.sql.auto.packages` 中补齐；其它宿主服务如需管理 App 版本三实体，同样把该包加入自己的 `jkit.sql.auto.packages`
5. **包名拼写**：`shared-pojo` 的注解包为 `annotations`（复数），`shared-api` 校验注解包为 `interfaces.annoation`（拼写如此），import 时注意
6. **分页依赖代理模式**：`pageVoBuildType()` 需要容器内存在对应 `IDelegateInvoker` 提供者（`@EnableCommonPack` 已默认装配 `SimpleDelegateInvoker`）
7. **`OrderedModelDeserializer` 不自动注册**：需要反序列化排序字段时，自行注册到 ObjectMapper（或 `@JsonDeserialize` 标注字段）

## 许可证

本项目采用 Apache License 2.0 许可证，详情请参阅 [LICENSE](../LICENSE) 文件。

---

**最后更新**: 2026年9月
**版本**: 1.0-SNAPSHOT
