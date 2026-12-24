# Service-Template 模块 - 通用服务模板契约

## 概述

Service-Template 模块（`com.tbs:service-template`）集中承载平台通用服务模板、实体契约接口、树服务契约与通用 CRUD i18n 资源。模块只提供接口、抽象模板和自动配置，不引入 system/shared 的用户、公司、角色等业务实现；业务模块只需依赖本模块即可复用模板，无需引入整个 shared-api。

## 模块结构

```text
service-template/
├── com.tbs.service.template
│   ├── 服务模板接口与抽象基类（IServiceTemplate、AbstractService、AbstractFullFeatureServiceTemplate 等）
│   ├── 批量错误处理（IBatchServiceErrorHandler、DefaultBatchServiceErrorHandler、WarnLogBatchServiceErrorHandler）
│   ├── 审计服务（IAuditService、AbstractAuditService）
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

- **职责**：定义标准 save/delete/query 契约，并在抽象模板中统一实现事务边界、审计、主键缓存、分页与钩子调用。
- **使用方式**：业务 Service 实现 `IXxxService extends IServiceTemplate<T, K>`，实现类按删除策略继承 `AbstractLogicDeleteFullFeatureServiceTemplate` 或 `AbstractPhysicDeleteFullFeatureServiceTemplate`。模板通过 `AopContext.currentProxy()` 自调用钩子，宿主需开启 `@EnableAspectJAutoProxy(exposeProxy = true)`。

#### 关键钩子

| 钩子 | 调用时机 | 默认行为 |
|------|----------|----------|
| `handleInsertBeforeCommit` | 新增入库前 | 原样返回入参 |
| `handleUpdateBeforeCommit` | 合并旧值之后、提交更新之前 | 原样返回合并后的实体 |
| `handleDeleteBeforeCommit` | 删除入库前 | 原样返回入参 |
| `compareAndUpdateValue` | 更新流程中合并新旧值 | 抽象方法，子类必须实现 |
| `pageVoBuildType` | 分页构建 | 抽象方法，指定 `IDelegateInvoker` |
| `inUseDataScope` | `queryAndPage` 且 `useDataScope()` 为 true 时 | 空实现，用于注入数据权限 |
| `afterInsertCommitted` / `afterUpdateCommitted` / `afterDeleteCommitted` | 事务提交后 | 插入为空操作；更新、删除默认失效主键缓存 |
| `evictIdCacheAfterCommit` | 事务提交后（供绕过 save 模板的状态流转使用） | 失效指定主键的模板主键缓存 |

#### 事务边界

`save`、`saveBatch`、`deleteById`、`deleteByIds` 在模板层已标注 `@Transactional(rollbackFor = Exception.class)`。

子类覆写这些方法时**必须自行补上同语义事务注解**；Spring 不会从父类实现方法继承事务属性，漏注会导致覆写入口实际运行在无事务状态。

#### 批量错误处理

批量流程逐项执行钩子、审计、缓存失效，并通过 `getBatchServiceErrorHandlerOrDefault()` 回调 `IBatchServiceErrorHandler`：

- 默认实现 `DefaultBatchServiceErrorHandler`：原样抛出捕获异常，触发整批回滚。
- `WarnLogBatchServiceErrorHandler`：仅输出警告日志，跳过失败项，其余项正常提交。
- 子类可覆写 `getBatchServiceErrorHandler()` 自定义策略；返回 `null` 时模板回退到默认实现。
- 处理器决定“整批回滚还是跳过单项”，事务边界仍由 `@Transactional` 统一管理，两者不重复承担职责。

#### 主键缓存

模板内置的主键缓存**只为按主键查询与批量查询服务**，最初目标是解决“批量查询场景下单个 id 查询没有复用缓存”的问题：

- 缓存键格式：`实体简单类名:主键`。
- `queryById` / `queryByIds` 先读缓存，未命中的主键合并为一次批量回查后回填。
- 写路径读取旧值使用 `queryByIdsFromDb` 绕过缓存，避免业务钩子原地修改缓存中的实体引用。
- 更新、删除在事务提交后失效对应主键缓存；回滚时不会污染缓存。
- 该缓存不承载非主键维度查询，也不要把它当作通用对象缓存使用。

#### 提交后副作用

`afterInsertCommitted` / `afterUpdateCommitted` / `afterDeleteCommitted` 统一在事务提交后执行；无事务上下文时立即执行。

- 可用于缓存失效、事件发布、联动清理等事务外副作用。
- 这些钩子内的异常**不会**被批量错误处理器接管，子类覆写时需自行兜底。
- 插入默认无操作；更新、删除默认失效主键缓存，子类可追加自身外层缓存的失效逻辑。

#### 子类外层缓存约定

子类可以在自身方法上继续使用 `@Cacheable`、`@CacheEvict`、`@Caching` 等外层缓存，模板不接管其失效：

- 外层缓存失效发生在方法返回时，可能早于事务提交，与主键缓存的提交后失效存在时间差。
- 如需与主键缓存严格对齐，应把外层缓存失效迁入 `afterXxxCommitted`，或为外层缓存配置 TTL 兜底。
- 外层缓存键维度、失效范围由子类自行维护，模板不感知。

### 删除策略模板

| 模板 | 删除语义 | 提交方式 | `isDeleted` 判定 |
|------|----------|----------|------------------|
| `AbstractLogicDeleteFullFeatureServiceTemplate` | 逻辑删除 | 将删除标志写入实体后调用 `updateByPrimaryKeyList` | 实体 flag 等于 `getFlagDeleted()` |
| `AbstractPhysicDeleteFullFeatureServiceTemplate` | 物理删除 | 按 id 调用 `deleteByIdList` | 入参实体为 `null` |

子类需按删除策略继承对应模板，并实现 `getFlagDeleted()`（逻辑删除）或直接使用物理删除模板。

### 审计支持

`IAuditService` 提供 `getCurrentUserId()` 与 `onCreate` / `onUpdate` / `onDelete` 三个审计入口。`AbstractAuditService` 会在实体实现对应审计接口时填充创建、更新、删除的时间与操作人字段。

子类通过覆写 `getAuditServiceSupport()` 返回审计实现；未提供时模板跳过审计逻辑。审计在事务提交前执行，实体不存在时仅记录警告。

### 批量错误处理器

`IBatchServiceErrorHandler<T>` 按操作类型回调三类方法：

| 方法 | 触发场景 |
|------|----------|
| `onInsertError` | `saveBatch` 中新增项钩子或审计失败 |
| `onUpdateError` | `saveBatch` 中更新项合并、钩子或审计失败 |
| `onDeleteError` | `deleteByIds` 中删除项钩子或审计失败 |

- `DefaultBatchServiceErrorHandler`：原样抛出异常，交由事务统一回滚。
- `WarnLogBatchServiceErrorHandler`：记录警告日志后跳过当前项。
- 子类覆写 `getBatchServiceErrorHandler()` 可注入自定义实现，返回 `null` 时回退到默认实现。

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
