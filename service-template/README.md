# Service-Template 模块 - 通用服务模板契约

## 概述

Service-Template 模块（`com.tbs:service-template`）集中承载平台通用服务模板、实体契约接口、树服务契约与通用 CRUD i18n 资源。模块只提供接口、抽象模板和自动配置，不引入 system/shared 的用户、公司、角色等业务实现；业务模块只需依赖本模块即可复用模板，无需引入整个 shared-api。

## 模块结构

```text
service-template/
├── com.tbs.service.template
│   ├── 服务模板接口与抽象基类（IServiceTemplate、AbstractFullFeatureServiceTemplate 等）
│   ├── ITreeStructService / AbstractTreeStructService
│   ├── entity/        # IBaseEntity、审计接口、数据权限、状态标志等实体契约
│   ├── constant/      # SharedI18nConstant
│   └── config/        # 自动配置、模块属性、消息源提供者
└── resources/
    ├── messages-service-template.properties
    ├── messages-service-template_en_US.properties
    └── META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
```

## 依赖关系

| 依赖模块 | 类型 | 用途 |
|----------|------|------|
| `com.tbs:common` | 编译 | AssertUtil、I18nUtil、PageVO、CollUtil、PageUtil 等通用能力 |
| `com.tbs:sql-api` | 编译 | IFrameworkMapper、条件构建、分页与 DSL 契约 |
| `com.tbs:tree-api` | 编译 | ITreeStorable、ITreeStore、TreeNodeModel |
| `com.tbs:cache-api` | 编译 | CacheUtils，服务模板主键缓存读写 |

本模块不依赖 `shared-api` 与 `shared-pojo`，避免循环依赖。反向依赖本模块的有 `shared-pojo`、`dic-api`、`system-api`、`default-system-impl` 与 `app`。

## 配置项

| 配置键 | 类型 | 默认值 | 说明 |
|--------|------|--------|------|
| `tbs.service-template.enable` | boolean | true | 模块总开关，关闭后不注册 i18n 消息源提供者 |

## 核心组件

### IServiceTemplate 与 AbstractFullFeatureServiceTemplate

- **职责**：定义标准 save/delete/query 契约，并在抽象模板中实现事务、审计、缓存、分页与钩子调用。
- **关键钩子**：`insertNew`、`updateBy`、`handleDelete`、`compareAndUpdateValue`、`deletePending`、`pageVoBuildType`、`inUseDataScope`。
- **使用方式**：业务 Service 实现 `IXxxService extends IServiceTemplate<T, K>`，实现类按删除策略继承 `AbstractLogicDeleteFullFeatureServiceTemplate` 或 `AbstractPhysicDeleteFullFeatureServiceTemplate`。模板通过 `AopContext.currentProxy()` 自调用钩子，宿主需开启 `@EnableAspectJAutoProxy(exposeProxy = true)`。

### 实体契约接口

`entity/` 包提供 `IIdentifiable`、`IFlagable`、`IBaseEntity`、`ICommonAuditableEntity` 以及创建/更新/删除时间与操作人审计接口、`ICustomDataScopeEntity`。实体只实现所需接口，不抽带字段的实体基类。

### 树结构服务

`ITreeStructService` 与 `AbstractTreeStructService` 基于 `ITreeStore<Long>` 封装节点挂载、叶子删除、子节点、根节点判断与结构重建，实体主键需为 `Long`。

## 启用方式

引入 Maven 依赖：

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>service-template</artifactId>
</dependency>
```

i18n 消息源通过 Spring Boot 自动配置注册；开启或关闭使用 `tbs.service-template.enable`。

## i18n 资源

| Key | 中文 | 英文 |
|-----|------|------|
| `crud.delete.id.empty` | 空Id无法被删除 | ID cannot be empty for deletion |
| `crud.save.entity.empty` | 空对象无法被保存 | Entity cannot be empty for saving |
| `crud.save.entity.not.exists` | 实体数据不存在，无法保存 | Entity does not exist, cannot save |
| `crud.update.entity.not.exists` | 实体数据不存在，无法更新 | Entity does not exist, cannot update |
| `crud.delete.entity.not.exists` | 需要删除的实体Id{0} 不存在。 | Need Delete Entity Id {0} not exists |
| `crud.audit.entity.not.exists` | 实体数据不存在，无法处理审计 | Entity does not exist, cannot process audit |
