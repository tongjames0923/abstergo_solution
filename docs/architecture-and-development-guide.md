# 项目架构与开发规范说明（二开与第三方开发者版）

> 用途：面向二次开发读者与第三方开发者，建立“项目怎么分层、关键路径在哪、按什么规范写、如何选择实现路径、哪些可复用、哪些需按需调整”的统一认知。
> 适用读者：准备在本项目上新增后台功能/业务接口/技术能力的开发者，以及要接入本平台登录、消息推送、长连接、升级或轻量 RPC 的第三方开发者。
> 前置阅读：无；建议先按 [quick-start](quick-start/README.md) 跑起基础链路，再读本文。
> 读完能做到：① 说出模块边界与关键请求链路；② 按项目惯例写出可评审的后端/前端改动；③ 针对 CRUD、业务接口、技术能力、第三方接入等场景选择合适路径并说明取舍。
> 事实基线：基于当前仓库源码、根 `pom.xml`（Spring Boot 3.3.5 / Java 21 / Dubbo 3.3.4）与 [docs/guideline/](guideline/01-项目总览.md) 核对（最后核对：2026-12-26）。个别旧文档存在数字/版本差异时，以源码与 POM 为准。
> 范围边界：本文是**入口型架构与规范摘要**，不替代 [docs/guideline/](guideline/01-项目总览.md) 全量规范、专题设计文档与各模块 README；不展开具体业务全量实现，也不引入其他开源项目文档的技术事实。

## 0. 阅读导航

| 你的目标 | 推荐阅读 |
|----------|----------|
| 先跑起来并完成登录 | [quick-start/README.md](quick-start/README.md) → [环境搭建](quick-start/01-environment.md) → [后端启动](quick-start/02-backend-start.md) → [前端启动](quick-start/03-frontend-start.md) → [首个 API 调用](quick-start/04-first-api-call.md) |
| 完成第一个二开功能 | [quick-start/05-first-business-feature.md](quick-start/05-first-business-feature.md) + 本文 [第 3 章](#3-编码与开发规范摘要)、[第 4 章](#4-协作与交付流程)、[第 5 章](#5-二次开发实现路径与选型建议) |
| 接入第三方客户端/RPC | 本文 [第 6 章](#6-第三方开发者接入路径) → [quick-start/06-third-party-integration.md](quick-start/06-third-party-integration.md) |
| 查找编码/分层规则原文 | [02 中间件模块规范](guideline/02-中间件模块开发规范.md)、[03 功能模块规范](guideline/03-功能模块开发规范.md)、[04 接口与上线规范](guideline/04-接口设计与上线规范.md)、[05 前端规范](guideline/05-前端开发规范.md)、[07 CR 检查清单](guideline/07-Code-Review检查清单.md) |
| 排查启动/联调问题 | [quick-start/07-troubleshooting.md](quick-start/07-troubleshooting.md) |
| 把已有 Dubbo 微服务方法配置成 HTTP 接口 | [quick-start/08-generic-api-http.md](quick-start/08-generic-api-http.md) → 本文 [1.6 微服务转 HTTP 接口详解](#16-微服务转-http-接口泛化-api详解) |
| 同一接口多来源调用、跨服务实例全量盘点与数据处理器 | [quick-start/09-provider-routing-and-data-handler.md](quick-start/09-provider-routing-and-data-handler.md) → 本文 [1.7 多来源路由与数据处理器详解](#17-多来源路由与数据处理器详解) |
| 了解项目自研/内建特色能力 | 本文 [1.5 项目内部特色能力速览](#15-项目内部特色能力速览) |

**事实来源优先级**：源码/配置与根 `pom.xml` ＞ `docs/guideline/` 规范分册与专题设计文档 ＞ 本文与 [README.md](../README.md) 摘要。摘要与源码冲突时按源码修正文档，不要把旧摘要当基线。

## 1. 整体架构与关键路径

### 1.1 项目定位

Abstergo Solution 是基于 **Java 21 + Spring Boot 3.3.5 + Dubbo 3.3.4 + Nacos** 的微服务快速开发平台：

- 后端主应用 `app`（`app-service`，默认 `:8083`）通过**注解驱动装配**整合 Web、安全认证、SQL、缓存、MQ、OSS、推送、脚本引擎、事件编排等能力；
- 技术型模块尽量拆分 `api`（契约，不含具体实现依赖）与 `impl`（实现），业务只依赖契约；
- 提供可运行配套服务：`dic-service`（数据字典）、`logging`（日志采集/报表）、`cdc-service`（数据库变更捕获，可选）；
- 前端为 Vue 2 + Element UI 管理后台 `app-ui-vue`（开发端口 `:9528`）；
- 对外提供 Java SDK（`sdk`）与 C# SDK（`sdk-csharp`），以及不纳入 Maven 的 Go 轻量 Dubbo 提供者套件（`dubbo-go-starter` 库 + `dubbo-db-demo` 示例）。

### 1.2 系统拓扑

```mermaid
flowchart LR
    subgraph CLIENTS["访问方"]
        UI["app-ui-vue<br/>Vue 2 + Element UI :9528"]
        SDK["Java SDK / C# SDK"]
        TP["第三方 HTTP 调用方"]
    end
    subgraph GATEWAY["接入层"]
        NG["Nginx（生产入口，参考 nginx.conf）<br/>静态资源 + /api 反代"]
    end
    subgraph SVCS["后端服务（Dubbo RPC + Nacos 注册/配置）"]
        APP["app 主应用 :8083<br/>认证/系统管理/缓存/OSS/推送/事件编排/泛化调用"]
        DIC["dic-service（数据字典）"]
        LOG["logging（日志服务）"]
        CDC["cdc-service（可选）<br/>Debezium 捕获 → RabbitMQ"]
        GO["Go 轻量提供者 :20001<br/>dubbo TCP + hessian2"]
    end
    subgraph INFRA["基础设施（etc/docker/docker-compose.yml）"]
        MYSQL[("MySQL 8.4 :3306")]
        REDIS[("Redis 6.2 :6379")]
        MQ[/"RabbitMQ 4.3 :5672"/]
        MINIO[("MinIO :9000")]
        NACOS["Nacos v2.5.3 :8848"]
        XXL["xxl-job-admin :9898"]
        DUBBO["Dubbo Admin :9600"]
    end
    UI --> NG --> APP
    SDK --> APP
    TP --> APP
    APP -->|"Dubbo RPC"| DIC
    APP -->|"泛化调用 / Dubbo"| GO
    APP -->|"MQ（可选日志链路）"| LOG
    APP --> MYSQL & REDIS & MQ & MINIO
    APP & DIC & LOG & GO -.->|"注册/配置"| NACOS
    APP -.->|"调度任务"| XXL
    NACOS --- DUBBO
    CDC -->|"CdcEvent"| MQ
```

> 说明：本地依赖由 `etc/docker/docker-compose.yml` 拉起；各服务默认 `NACOS_ADDRESS=127.0.0.1:8848`，Nacos 配置导入带 `optional:` 前缀，Nacos 暂不可用时主应用可回退本地 profile 启动（见 [application.yml](../app/src/main/resources/application.yml)）。

### 1.3 核心模块职责

根 `pom.xml` 当前聚合 **26 个 Maven 模块**（含 `updater-gui`；`updater-gui` 文档并入 [updater/README.md](../updater/README.md)）。另有两个独立 Go module（`dubbo-go-starter`、`dubbo-db-demo`）、独立 Go 客户端工程 `sdk-csharp`、独立前端 `app-ui-vue`，均不纳入根 POM。

#### 基础层（被其它模块依赖，无业务语义）

| 模块 | 职责 | 关键入口/说明 |
|------|------|---------------|
| [common](../common/README.md) | 断言与异常分级、i18n、分页、JSON/类型化载荷、DataHolder、delegate、UUID、多来源 provider | `AssertUtil`、`I18nUtil`、`PageVO`、`JsonUtils`、`ITransformer` |
| [async](../async/README.md) | 线程池、事件广播（纯分发模型）、任务调度（时间轮/延迟）、本地锁 | `@EnableTbsAsyncPack`；线程、调度、广播相关包在 `com.tbs.async` / `thread` / `broadcast` / `schedule` / `lock` |
| [sql](../sql/README.md) | 注解驱动 SQL 构建、多方言查询与多数据源路由；替代手写 Mapper SQL 的优先方案 | `IQueryEngine` / `QueryEngine`、`GenericMapper`、`QueryPageModel`；各 `sql-*-impl` 方言由自动装配生效 |
| [web](../web/README.md) | Web 框架聚合：`web-api` 汇总契约 + `web-core`/`web-result`/`web-context`/`web-security`/`web-generic` 五组 api/impl | `BaseController`、`AjaxResult`、`ResponseAjaxAspect`、安全上下文传播、泛化调用；`@EnableWebPack` |
| [service-template](../service-template/README.md) | 通用服务模板、实体/树服务契约、审计钩子、批量错误处理、逻辑/物理删除策略模板 | `IServiceTemplate`、`AbstractFullFeatureServiceTemplate`、`AbstractLogicDeleteFullFeatureServiceTemplate` |

#### 契约/实现层（技术能力与业务能力契约）

| 模块 | 职责 | 二开关注点 |
|------|------|------------|
| [shared](../shared/README.md) | 共享实体/枚举/查询条件（`shared-pojo`）与 Mapper/校验契约（`shared-api`） | 业务实体、Q 查询条件、`@Table` 索引声明的落点 |
| [cache](../cache/README.md) | TTL 缓存、多级缓存（Caffeine L1）、`@ExpireOn`、`@CacheTransform`、跨节点失效广播 | `CacheNamesConstants` 必须常量化；`@EnableTbsCache` |
| [tree-struct](../tree-struct/README.md) | 内存多叉树 + 闭包表持久化实现（公司/部门树等） | 树契约在 `tree-api`，默认实现 `closure-list-impl` |
| [dynamic-view-route](../dynamic-view-route/README.md) | 动态视图路由（分组/版本/回滚）与动态表单配置 | `view-route-api` + `view-route-default-impl`；`@EnableViewControl` |
| [script-engine](../script-engine/README.md) | 脚本表达式引擎（内置 SpEL）与事件上报/触发/动作编排契约 | `script-api`；事件编排说明见 [script-engine-event-orchestration.md](script-engine-event-orchestration.md) |
| [system](../system/README.md) | 系统管理契约与默认实现（用户/角色组/公司/部门/版本/日志/泛化 API），并提供标准 CRUD 基类 | `system-api` 含 `com.tbs.app.web.AbstractCrudController`；`default-system-impl` 落地实现 |
| [dic](../dic/README.md) | 数据字典契约与独立服务 `dic-service`（Dubbo :20779） | `IDataDicService`；主应用通过 Dubbo 消费 |
| [logging](../logging/README.md) | 日志记录/提取契约与独立日志服务实现 | `logging-api` / `logging-impl` |
| [oss](../oss/README.md) | 对象存储统一门面与 MinIO 实现 | `OssClient` / `OssOperations`；`@EnableTbsOss` |
| [push-mod](../push-mod/README.md) | 双向长连接推送契约（协议/帧/投递记录）+ WebSocket/SSE 传输实现 | `push-api` 零传输 SDK 依赖；`@EnableTbsPush`、`@EnableTbsPushSse`；接入见 [push-usage-guide.md](push-usage-guide.md) |
| [mq-mod](../mq-mod/README.md) | 厂商无关 MQ v2 契约（记录驱动消费：主记录/消费台账/发送记录/单飞）与内存/DB 记录器 | `mq-api` 为契约；`mq-db` 含 `DbMqRecorder`；设计见 [mq-v2-design-outline.md](mq-v2-design-outline.md) |
| [cdc-mod](../cdc-mod/README.md) | 基于 Debezium Embedded 的数据库变更捕获契约与 MySQL/SQL Server 实现 | `cdc-api` + `cdc-*-impl`；无界面 |
| [redis-mod](../redis-mod/README.md) | Redisson 实现：分布式锁、缓存 L2、DataHolder、任务存储、MQ 记录/单飞 | `@EnableTbsRedis` |
| [rabbitmq-mod](../rabbitmq-mod/README.md) | MQ v2 的 RabbitMQ 传输适配、事件广播、日志通道 | `@EnableRabbitMq`、`@EnableTbsRabbitMqBroadcast` |
| [xxl-job-mod](../xxl-job-mod/README.md) | XXL-Job 执行器装配、JSON 任务执行器、后台任务批量驱动 | `@UseXxlJob` |
| [open-api-starter](../open-api-starter/README.md) | Knife4j/OpenAPI 文档装配与 `@AjaxResponseType` 响应 Schema 定制 | `@UseKnife4jPack`；当前根 POM Knife4j 版本 **4.5.0** |
| [updater](../updater/README.md) | 自动更新库（检查、多文件下载、部署脚本、版本持久化）与 Swing 演示 `updater-gui` | `AutoUpdater`；说明见模块 README |

#### 应用层与集成层

| 产物 | 定位 | 关键入口/说明 |
|------|------|---------------|
| [app](../app/README.md) | 主应用运行包：组装各平台能力，提供公共/私有 REST API，Jetty 容器、默认 `:8083` | `com.tbs.app.AppApplication`；控制器位于 `com.tbs.app.controller.publics` / `privates`（当前源码下共 40 个 `*Controller`）；配置说明见 [app/README.md](../app/README.md) |
| [app-ui-vue](../app-ui-vue/README.md) | Vue 2 管理后台；动态路由/动态表单/系统管理与事件编排页面 | `src/components/QuickUseManagementView`、`DynamicForm`、`DynamicTable` 等；开发代理 `/api → http://127.0.0.1:8083` |
| [cdc-service](../cdc-service/README.md) | 可运行 CDC 发出服务：捕获 SQL Server 变更并按配置发布 `CdcEvent` 到 RabbitMQ | 需 SQL Server + Debezium；可选部署 |
| [sdk](../sdk/README.md) | Java 客户端 SDK（纯 OkHttp + Jackson + SLF4J，无 Spring 依赖） | `com.tbs.sdk.TbsClient`；登录、消息中心、SSE 订阅、应用升级检查/下载 |
| [sdk-csharp](../sdk-csharp/README.md) | C# 客户端 SDK（`netstandard2.0`，`.NET Framework 4.6.2+` / `.NET 6/8`） | `TbsSdk.TbsSdkClient`、`TbsSdkOptions`；能力与 Java SDK 对齐 |
| [dubbo-go-starter](../dubbo-go-starter/README.md) / [dubbo-db-demo](../dubbo-db-demo/README.md) | Go 轻量 Dubbo 提供者套件：可复用库 + 示例提供者（`:20001`） | 独立 Go module，不纳入 Maven/Jenkins；仅 `dubbo://`(TCP)+hessian2；详见 [go-dubbo-provider-guide.md](go-dubbo-provider-guide.md) |

### 1.4 关键请求与能力链路

| 链路 | 经过的关键环节 | 源码/文档入口 |
|------|----------------|---------------|
| 后台列表/CRUD 请求 | `app-ui-vue` 页面/组件 → `src/utils/request.js` 注入令牌与语言头 → `/api` 代理到 `app:8083` → Controller（`BaseController` / `AbstractCrudController`）→ Service 模板（校验/事务/缓存/审计）→ `QueryEngine` / `GenericMapper` → MySQL；响应由 `ResponseAjaxAspect` 包装为 `AjaxResult{code,message,data}` | [02 规范](guideline/02-中间件模块开发规范.md)、[03 规范](guideline/03-功能模块开发规范.md)、[CRUD 默认能力指南](crud-default-capabilities.md) |
| 登录与令牌 | `POST /public/user/login/{grantType}`（如 `password`）→ 授权提供者校验 → 返回令牌与用户信息；后续请求带 `Authorization: <token>`；`/public/**` 免认证、`/private/**` 必须认证；前端 `request.js` 统一处理 405/468 会话失效/刷新流程 | [登录插件化架构](login-pluggable-architecture.md)、[04 规范 4.3-4.4](guideline/04-接口设计与上线规范.md) |
| 统一异常/校验 | Controller 不做业务判断；Service 用 `AssertUtil...i18n(key)...throwIt()` 抛分级异常，全局异常处理转 `AjaxResult`；`@Valid` 处理 Form 字段校验 | [03 规范](guideline/03-功能模块开发规范.md)、[i18n 实现说明](i18n-implementation-guide.md) |
| 权限与菜单 | 后端接口权限走 `@PreAuthorize("@preAuthUtils.*")`；前端动态菜单按后端下发的路由与按钮编码控制；新增接口/菜单需登记权限点 | [04 规范 4.4](guideline/04-接口设计与上线规范.md)、[05 规范 5.6](guideline/05-前端开发规范.md) |
| 缓存 | `@Cacheable` 等走 Spring Cache + `CacheNamesConstants`；跨节点失效广播与级联失效由 cache 模块提供；`CacheUtils` 用于显式缓存读写 | [cache/README.md](../cache/README.md)、[v1.8 发布说明](release/v1.8-release-notes.md) |
| 事件编排 | 业务埋点上报 `IEventReporter` → 订阅/条件规则（`ITrigger` / `IConditionEvaluator`）→ 按序执行 `ITriggerAction`；订阅与动作持久化 | [script-engine-event-orchestration.md](script-engine-event-orchestration.md) |
| 消息队列 | 业务经 MQ v2 契约 `IMqMessageProducer` 发送；`rabbitmq-mod` 提供 RabbitMQ 传输；消费端记录驱动，主记录/消费台账/发送记录由记录器承接 | [mq-v2-design-outline.md](mq-v2-design-outline.md)、[mq-mod/README.md](../mq-mod/README.md) |
| 推送/SSE | 客户端签票 `/private/push/auth` → 建连 `/private/push/sse/connect?push-ticket=...` → 上行 `/private/push/sse/upload`；SSE 只推信令，正文走消息中心拉取接口 | [push-usage-guide.md](push-usage-guide.md)、[push-mod/README.md](../push-mod/README.md) |
| 微服务转 HTTP 接口（泛化 API） | **只配置不改代码**：在 `sys_generic_api` + `sys_generic_api_param` 登记接口/方法/group/入参定义，网关经 `POST /public 或 /private/genric/call/{apiId}` 将 HTTP JSON 装配为 Dubbo 泛化 `$invoke`，`GET .../meta/{apiId}` 透出参数元数据；零接口 jar。旧 `/invoke` 信封入口保留兼容但已弃用 | 本文 [1.6 节](#16-微服务转-http-接口泛化-api详解)、[quick-start/08-generic-api-http.md](quick-start/08-generic-api-http.md)、[generic-api-architecture-rethink.md](generic-api-architecture-rethink.md) |
| 版本探针 | `GET /public/gateway/version` 返回 `version`、`versionCode`、视图路由版本与构建信息，用于蓝绿部署与路由兼容校验 | [app/README.md](../app/README.md)「网关版本探针」、[04 规范](guideline/04-接口设计与上线规范.md) |

### 1.5 项目内部特色能力速览

除通用 Spring Boot/Dubbo 能力外，本项目积累了一组**自研/内建、可直接复用于二开与第三方接入的资产**。外部开发者不必一开始通读全部源码，但应先知道这些能力存在及其边界，避免重复造轮子或走错实现路径：

| 特色能力 | 关键设计与作用 | 源码/权威文档 | 二开/第三方使用提示 |
|----------|----------------|---------------|----------------------|
| **微服务转 HTTP 接口（泛化 API）★** | **只做配置即可把任意标准 Dubbo 服务方法声明为 HTTP 接口**：主表登记接口/方法/`business`（Dubbo group）/`need_auth`/预认证链，子表登记入参顺序、名称、擦除类型、必填与示例；网关不持接口 jar、服务方不改代码，经 `POST /public 或 /private/genric/call/{apiId}` 返回 `AjaxResult.data`（远端返回值本体），`GET .../meta/{apiId}` 自描述；支持命名式/位置式 JSON、Dubbo 原生发现/负载均衡/集群容错，兼容 Java 与 Go 轻量提供者 | [泛化调用架构指南](generic-api-architecture-rethink.md)、[quick-start/08 详解](quick-start/08-generic-api-http.md)、本文 [1.6 节](#16-微服务转-http-接口泛化-api详解) | **二开/第三方优先了解**：仅适合单方法直出；需要多接口编排/聚合/业务校验仍写 Controller+Service；提供者 group 必须与 `business` 匹配（留空仅匹配无 group，`*` 不限）；新接入只用 `/call`，旧 `/invoke` 仅兼容；`need_auth=true` 只能走 `/private` |
| 注解驱动装配 + 契约隔离 | 模块通过 `@EnableTbs*`/`@Use*` 或自动装配按需启用；`AbstractAutoBeanRegister` 处理重复导入去重；`api`/`impl` 分离使业务只依赖契约、实现可替换 | [02 中间件模块规范](guideline/02-中间件模块开发规范.md)、[common/README.md](../common/README.md)、[web/README.md](../web/README.md) | 新能力先落在 `api` 契约与 `tbs.{module}.enable` 开关，业务不得直接依赖实现细节 |
| 默认 CRUD + 服务模板 + 表单配置自动生成 | `AbstractCrudController<T,K,Q>` 提供无 HTTP 注解的模板方法；服务模板统一事务、审计、逻辑删除、钩子与提交后缓存失效；前端 `QuickUseManagementView`/`DynamicForm*`/`DynamicTable` 提供默认管理页；`FormCreator` 可按 Controller 元信息生成表单配置草稿，再由 `FormEditor` 确认微调 | [CRUD 默认能力指南](crud-default-capabilities.md)、[system/README.md](../system/README.md)、[service-template/README.md](../service-template/README.md) | 标准后台功能优先复用；定制走配置、props、插槽、钩子或覆写 `super.*`，禁止复制默认实现另起一套 |
| 自研 SQL 引擎 + 数据访问边界 | `QueryEngine`（注解 Q 条件 → DSL → 多方言 SQL）+ `GenericMapper`；自动填充、逻辑删除拦截、多数据源路由；规范强制索引由真实查询驱动、只声明在 `@Table(indexes=...)`，禁止唯一索引与数据库业务约束兜底 | [sql/README.md](../sql/README.md)、[03 功能模块规范](guideline/03-功能模块开发规范.md)、[07 检查清单](guideline/07-Code-Review检查清单.md) | 新表/查询先按访问路径推导索引；业务判重、非空、状态合法性放 Service 校验，上线走迁移脚本 |
| 断言分级 + 模块化 i18n + 数据库动态消息 | `AssertUtil...i18n(key).params(...).errorLevel(...).throwIt()` 统一错误分级；各模块通过 `messages-{module}.properties` 自动注册中英资源；数据库消息表 `t_system_i18n_message` 由 `I18nServiceImpl` 作为自定义消息源，采用进程内快照、写提交后重载与手动刷新 | [i18n 实现说明](i18n-implementation-guide.md)、[common/README.md](../common/README.md) | 新增文案同步中英两份；需要运行时调整的文案可走后台消息管理，不要硬编码到代码或日志 |
| 类型化载荷序列化信封 | 内部序列化统一 `{type,payload}` 信封（`TypedPayloadUtils`/`ITypedPayloadFormat`/`ITransformer` 体系），解决多态对象与泛型集合在 Redis/MQ/CacheUtils 中类型丢失，并兼容旧普通 JSON；HTTP/前端契约 mapper 不启用自动信封 | [类型化载荷序列化说明](typed-payload-serialization-guide.md)、[common/README.md](../common/README.md) | 内部跨进程/持久化按 `ITransformer` 约定；不要自行 `new ObjectMapper()` 或依赖全局 default typing；对外 HTTP 保持普通 JSON |
| 动态视图路由/表单 + 版本管理与蓝绿探针 | 路由分组 + 版本历史/回滚（`rollbackToVersion` 复制目标版本生成新版本并继承最低兼容版本码）；`/public/gateway/version` 返回 `version`、`versionCode`、`viewVersion` 等，支撑蓝绿与路由兼容判定 | [dynamic-view-route/README.md](../dynamic-view-route/README.md)、[版本管理现状梳理](版本管理现状梳理.md)、[04 接口规范](guideline/04-接口设计与上线规范.md) | 菜单/页面路由优先通过视图路由配置与版本发布，不在前端硬编码；发布后核对版本探针与兼容性 |
| 事件上报—订阅—条件—动作编排 | `IEventReporter`（事件声明/上报）→ `IEventSubscriptionRegistry`（订阅）→ `ITrigger`/`IConditionEvaluator`（条件求值）→ `ITriggerAction`（动作执行），`IEventOrchestrator` 仅做编排门面；订阅与动作绑定持久化，支持模拟上报与单动作调试 | [script-engine-event-orchestration.md](script-engine-event-orchestration.md)、[script-engine/README.md](../script-engine/README.md) | 新增事件/动作实现对应 SPI 并注册 Bean；业务判断放条件/动作扩展，不改造编排门面；跨实例事件通过 MQ 上报而非在编排层造分布式逻辑 |
| MQ v2 记录驱动消费模型 | 厂商无关 `mq-api` 契约；记录器注册表 + 主记录/消费台账/发送记录分层，支持单飞互斥、消费与发送状态追踪、过期清理；提供内存、Redis、DB（`DbMqRecorder`）实现与 RabbitMQ 传输适配 | [MQ v2 设计概要](mq-v2-design-outline.md)、[mq-mod/README.md](../mq-mod/README.md)、[rabbitmq-mod/README.md](../rabbitmq-mod/README.md) | 业务只依赖 `mq-api`；消息头/负载格式与记录器按上下文规范配置；先想清楚幂等、去重与消费失败处理 |
| 推送消息中心（SSE/WS，信令与拉取分离） | 签票（`/private/push/auth`）→ 建连（SSE 或 WebSocket）→ 上行帧订阅/心跳；长连接只推信令，消息正文由消息中心分页拉取，天然具备落库、历史、未读与回执；`push-api` 契约与 `websocket-impl`/`sse-impl` 传输解耦 | [推送接入指南](push-usage-guide.md)、[push-mod/README.md](../push-mod/README.md) | 不要把大载荷塞进长连接；客户端断线重连/换票退避按指南实现，或直接使用官方 Java/C# SDK |
| 多语言 SDK + Go 轻量 Dubbo 提供者 | 可插拔统一登录端点 `/public/user/login/{grantType}`（密码/企微/第三方等适配器）；Java SDK（纯 OkHttp）与 C# SDK（netstandard2.0）对齐支持登录、消息中心、SSE、应用升级；Go 套件以独立二进制注册同一 Nacos（仅 `dubbo://` TCP + hessian2），由 Dubbo Admin 与 Java 泛化链路消费（零接口 jar） | [login-pluggable-architecture.md](login-pluggable-architecture.md)、[sdk/README.md](../sdk/README.md)、[sdk-csharp/README.md](../sdk-csharp/README.md)、[Go 指南](go-dubbo-provider-guide.md)、[泛化调用架构指南](generic-api-architecture-rethink.md) | 第三方按语言选 SDK 或 REST；Go 提供者仅承载少量简单 RPC 方法，不承载 Spring 生态/核心业务；SDK 升级只检查+下载，安装编排归宿主或 updater |
| 缓存治理、SQL 观测与后台调度 | 支持 TTL/多级缓存（Caffeine L1）、跨节点失效广播、级联失效与手动清缓存；JDBC 装饰层 SQL 日志与慢 SQL 阈值告警（默认 2s）；`IBackgroundJob` 经 XXL-Job 注册中心聚合发现、逐实例直连与有界并行执行；另提供可选 CDC 捕获服务 | [cache/README.md](../cache/README.md)、[v1.8 发布说明](release/v1.8-release-notes.md)、[xxl-job-mod/README.md](../xxl-job-mod/README.md)、[cdc-mod/README.md](../cdc-mod/README.md) | 缓存名必须使用 `CacheNamesConstants`；后台任务优先接入 XXL-Job，不新增进程内常驻定时线程；慢 SQL 阈值与缓存开关按环境配置 |

| **多来源路由 + 跨来源实例全量枚举** | 同一接口由本地 Spring Bean 与 Dubbo 远端实例共同提供：`IRouteMeta`（接口，不是 `@RouteMeta` 注解）自述 `business`/`version` 坐标，`@RoutingRef` 按坐标注入统一代理（本地优先、远端兜底），`IRegistryCenter` 遍历 `spring`/`dubbo` 贡献者全量枚举实例；`/public/provider/contributors` 贡献者探针可查看来源与实例清单 | [多来源路由使用指南](object-provider-usage-guide.md)、[注册中心实现指南](registry-center-implementation-guide.md)、[quick-start/09](quick-start/09-provider-routing-and-data-handler.md) | 多实现接口用 `@RoutingRef` + `IRouteMeta`，字段不能再叠 `@Resource`/`@DubboReference`；本地实现未声明坐标且 `@RoutingRef` 指定 `business` 时永不命中；默认 `noProvider` 仅告警并返回 `null`，需立即暴露缺提供者时用 `ErrorThrowNoProviderHandler`；无实时上下线事件（秒级延迟） |
| **微服务数据处理器（ITableDataHandler）** | `ITableDataHandler`（项目内无 `IDataHandler`）+ `TableDataHandlerRegistry` 跨本地/远端全量盘点数据处理器，按 `handlerId` 选用（坐标寻址优先、`getId()` 兜底）；支持 CSV 上传解析、处理器选项/ID 校验、示例模板下载；内置 `UserImportDataHandler`（用户导入，事务回滚）、`SimpleJsonLogDataHandler`、远程 `RemoteTableDataOperator`（`logging-impl` 经 `@DubboService` 导出，输出表格摘要/数值统计/行采样） | [ITableDataHandler 指南](quick-start/09-provider-routing-and-data-handler.md)、[object-provider-usage-guide.md](object-provider-usage-guide.md)、[app/README.md](../app/README.md) | 新增处理器实现 `ITableDataHandler` 并注册本地 Bean 或 `@Bean @DubboService`；`handle(TableData)` 只处理表格数据，不做分页查询/通用查询接口；当前 `TableData` 在内存中解析，超大文件需分批；`handlerId` 应保持稳定；跨远端发现依赖同一 Nacos 与 provider 开关 |

> 这些能力是项目的“默认资产”，但并非所有场景都必须启用：使用前先对照[第 5 章选型表](#5-二次开发实现路径与选型建议)与[模块地图](../README.md#模块地图)中各模块 README 的限制说明；版本与默认值仍以源码/配置/POM 为准。

### 1.6 微服务转 HTTP 接口（泛化 API）详解

**一句话定位**：**只做配置，就能把一个标准 Dubbo 微服务方法声明成 HTTP 接口**——不写 Controller、网关不持目标接口 jar、服务方不改代码。这是项目对二开与第三方接入最具复用价值的内部能力之一，完整操作步骤见 [quick-start/08-generic-api-http.md](quick-start/08-generic-api-http.md)，设计与实测记录见 [generic-api-architecture-rethink.md](generic-api-architecture-rethink.md)。

#### 1.6.1 价值、适用与不适用

| 维度 | 说明 |
|------|------|
| 对二开开发者 | 已有系统/日志/字典/业务 Dubbo 服务或 Go 轻量提供者，可直接以 HTTP+JSON 暴露给前端、第三方、低代码或脚本调用，无需为每个方法编写薄 Controller、Form/VO 与 OpenAPI 注解 |
| 对第三方接入者 | 免接口 jar，按统一 HTTP 契约调用；复用 `AjaxResult`、`/public` `/private` 分区、登录/预认证链与 i18n 错误提示 |
| 对服务提供方 | 只按标准 Dubbo 语义发布（Java `@DubboService(group=...)`；Go `service.json`），**不依赖本项目任何自定义接口**，临时小模块也可接入 |
| 适用边界 | 本质是“单个方法直出 + 协议适配”；**不做编排/聚合/BFF**。需要多接口组合、跨服务事务、复杂业务校验/状态机或返回结构整形时，仍写 `app` Controller + Service（见[第 5 章](#5-二次开发实现路径与选型建议)） |
| 不适用/高风险 | 把高敏内部 Dubbo 方法直接登记为匿名 `/public` 接口；期望按 API 精细配置负载均衡/重试（当前未支持）；用无参/任意类型的模糊登记逃避参数定义 |

#### 1.6.2 调用链与核心组件

```text
HTTP JSON
  → AbstractGenericInvokeController（/public 或 /private/genric/call/{apiId}；/meta/{apiId}）
  → GenericApiConfigLoader（sys_generic_api + sys_generic_api_param → GenericApiConfig）
  → GenericArgumentAssembler（命名式对象/位置式数组 → 登记 paramTypes + args，不猜类型）
  → ConfiguredGenericApiInstance（need_auth 断言 + pre_auth_beans 预认证链 + $invoke 编排）
  → GenericReferenceHolder（ReferenceConfig<GenericService>，按 interfaceName#business 缓存）
  → Dubbo 原生服务发现/路由/负载均衡/集群容错
  → 提供者方法执行 → AjaxResult.data = 远端返回值本体
```

| 组件 | 位置/角色 |
|------|-----------|
| 数据模型 | `SystemGenericApiEntity`（表 `sys_generic_api`，主配置）+ `SystemGenericApiParamEntity`（表 `sys_generic_api_param`，一行一个入参）；元信息唯一真源是库内登记 |
| 服务层 | `IGenericApiService` 新增 `getInvokableApi` / `getPublicInvokableApi`；`ISystemGenericApiParamService` 管理入参定义与缓存（`CacheNamesConstants`） |
| 抽象入口 | `com.tbs.web.generic.AbstractGenericInvokeController`（`web-generic-impl`）定义 `POST /call/{apiId}` 与 `GET /meta/{apiId}` |
| 具体入口 | `GenricInvokeController`（`/private/genric`，登录+账号激活）与 `PublicGenricInvokeController`（`/public/genric`，匿名但拒绝 `need_auth=true` 配置） |
| 网关适配 | `GenericApiConfigLoader` 把实体映射为不依赖实体包的中立 `GenericApiConfig`（web 模块不反向依赖 shared-pojo） |
| 管理面 | `GenericApiController`（`/private/admin/generic-api`，含 `params/{apiId}`、`saveWithParams` 等）；前端新页面 `views/admin/generic-api-config/index.vue` + `api/generic-api-config.js` |

#### 1.6.3 HTTP 契约

| 方法与路径 | 认证要求 | 入参/出参 | 说明 |
|------------|----------|-----------|------|
| `POST /public/genric/call/{apiId}` | 免登录 | body：命名式 JSON 对象或位置式 JSON 数组；可带 query `version`；`data`=远端返回值本体 | 只允许 `need_auth=false` 的启用配置；`need_auth=true` 在此入口加载配置即被拒绝 |
| `POST /private/genric/call/{apiId}` | 需登录令牌 + 账号激活，并执行配置的 `pre_auth_beans` | 同上 | `need_auth=true` 的配置只能走本入口（对外调用推荐方式） |
| `GET /public 或 /private/genric/meta/{apiId}` | 随入口分区 | `data`=按签名顺序排列的参数定义（`order/name/type/required/description/example`） | 新链路自描述入口，供调用方/前端动态渲染表单与试调用；新入口未额外提供 Swagger 注解 |

- **路径拼写**：调用入口历史拼写为 `/genric/`（非 `/generic/`），`generic` 只出现在管理路径 `/private/admin/generic-api/**`；调用时必须使用 `/genric/call/{apiId}`。
- **响应**：成功时 `AjaxResult{code=200,message,data}`，`data` 直接是远端方法返回值本体（**单层**）；失败时统一抛给全局异常处理返回 `code≠200` + i18n 文案；远端业务异常只取结构化描述并限长，完整堆栈写网关日志（不随响应返回）。
- **旧入口**：`POST /public 或 /private/genric/invoke` 是旧信封式入口（`HttpInvokeForm` + `ApiInvokeResultVo` 双层成功标志 + 调用方传 `exceptdClassName`），旧类/旧控制器已标 `@Deprecated` 但行为保持不变；**新接入只用 `/call` 与 `/meta`**，旧入口仅用于存量调用方迁移过渡。

#### 1.6.4 配置字段与参数口径

| 表 | 关键字段 | 口径 |
|----|----------|------|
| `sys_generic_api` | `apiId`、`apiName`、`appName`、`business`、`interfaceName`、`methodName`、`needAuth`、`version`、`preAuthBeans`、`flag`、`description` | `business` 映射 Dubbo `group`：**留空只匹配未声明 group 的提供者，带 group 的提供者必须登记相同值，要不限分区必须显式填 `*`**；`version` 是业务配置版本，不映射 Dubbo 服务版本，请求 `?version=` 与登记版本（双方均非空）不一致时报错；`appName` 为登记/展示用，不参与 Dubbo 实例选择 |
| `sys_generic_api_param` | `apiId`、`paramOrder`、`paramName`、`paramType`、`requiredFlag`、`description`、`example`、`flag` | `paramOrder` 从 0 连续且与签名顺序一致；`paramName` 可空（留空只能位置式）；非空名称同 API 内不可重复；`paramType` 不可为空 |

**`paramType` 类型口径**：

- 基本类型写 Java 关键字（`long` / `int` / `boolean`），不能写包装类；
- 对象/集合写**擦除后的 JVM 类名**（`java.lang.String`、`java.util.List`、`com.x.BarDTO`），**不写泛型串**；POJO 以 JSON 对象（Map 形态）传入，元素/字段由服务端按真实方法签名还原；
- 枚举写全限定名，调用时传枚举名字符串（如 `"RUNNING"`）；`BigDecimal` 等写全限定名；
- Java 提供者可按「方法名 + 精确参数类型」定位同名重载；Go 轻量提供者不支持同名重载，且其 `generic_service` filter 按 Go 方法真实签名还原、忽略 `$invoke` 的 `types`，因此 Go 侧 `service.json` 签名与 Java 侧登记必须人工保持一致。

**请求体装配规则**（`GenericArgumentAssembler` 严格执行）：

1. 命名式对象：按登记顺序按参数名取值，缺少必填报错、出现未登记键报错；任何参数名为空都不能走命名式；
2. 位置式数组：长度必须等于登记参数个数，否则报个数不匹配；
3. 无参方法：可省略 body 或传 `{}`/`[]`；**未登记参数但 body 非空** → 报 `GENERIC.API.PARAM_DEF_MISSING`（绝不按值猜类型）；
4. 有参数但 body 为空：全部参数非必填时统一传 `null`，存在任一必填则报必填缺失。

#### 1.6.5 鉴权、管理面与配置流程

- **鉴权**：入口分区（`/public` 匿名、`/private` 登录+账号激活）先过滤；`need_auth` 控制配置是否必须登录（`true` 只能走 `/private`）；`pre_auth_beans` 为逗号分隔的预认证 Bean 标识，在 `ConfiguredGenericApiInstance` 中逐个执行，可用值由 `GET /private/admin/generic-api/allPreAuth` 返回（如 `AccountActived`、`DeveloperUse`、`SuperAdmin`）。匿名 `/public` 不应配置依赖登录态的预认证。
- **推荐配置入口**：后台「泛化API配置」页面（一个弹窗同时提交 API 声明与入参定义，保存时按行序重算/校验 `paramOrder`，支持按 `/meta` 自动渲染表单并试调用）；也支持 `POST /private/admin/generic-api/saveWithParams` 一次性保存 `{apiConfig, params}`，或参考 [demo_generic_api.sql](../etc/sql_file/demo_generic_api.sql) 通过 SQL 预置测试数据。
- **存量库升级**：[upgrade_sys_generic_api.sql](../etc/sql_file/upgrade_sys_generic_api.sql)（加 `business` 列 + 建 `sys_generic_api_param` 表；仅旧库执行一次，当前代码自动建表或已升级的库不要重复执行）。
- **菜单/权限**：新页面需在路由管理登记（`path=generic-api-config`、`component=/admin/generic-api-config/index.vue`、菜单 key `view.menu.develop.generic.api.config`），或执行 [route_generic_api_config.sql](../etc/sql_file/route_generic_api_config.sql)；若启用 API 权限治理，再按项目约定登记 API 权限点（type=3）。旧「泛化API管理」页面对应旧 `/invoke` 链路，勿混用。
- **接口权限/安全**：只登记业务需要的 Dubbo 方法；私有方法设置 `need_auth=true` 与合适的 `pre_auth_beans`；生产环境结合网络访问控制与生产凭据；不要开放内部管理/敏感查询方法。

#### 1.6.6 现状边界与迁移

1. **Dubbo 原生分流**：新链路把实例选择交给 Dubbo 原生链（默认随机负载均衡、`failover` + `retries=2` 全局配置；group 由 `business` 控制）；**按 API 配置 `loadbalance`/`cluster`/`retries`、标签透传灰度等当前未实现**，条件路由规则也尚未在网关接入配置中心（以架构方案现状为准）。非幂等接口上线前需评估全局重试影响。
2. **Go 提供者**：Go 服务按标准 Dubbo 注册后可接入泛化链路；`services[].group` 必须与登记 `business` 匹配；Go 侧不产出 `sys_generic_api` 登记辅助数据；Java 网关到 Go 提供者的端到端实测仍以开发者实机验证为准（Dubbo-go 泛化客户端直连已实测的部分见 [Go 指南](go-dubbo-provider-guide.md)）。
3. **旧链缺陷隔离**：旧 `/invoke` 链路的已知缺陷（如参数名折叠覆盖、按实例重复构建引用、类型契约外泄等）保留在旧实现中，新链路不复用旧调用路径；存量调用方按 API 粒度迁移：执行升级 SQL → 补充参数登记与 `business` → 新页面/接口先验证 → 调用方从 `/invoke` 切 `/call` → 全量切完后再单独立项清理旧链。
4. **快速试通**：内置演示提供者在 `logging-impl`（`group=demo`），登记数据见 [demo_generic_api.sql](../etc/sql_file/demo_generic_api.sql)；按 [quick-start/08-generic-api-http.md](quick-start/08-generic-api-http.md) 启动日志服务、导入演示数据即可用 `/public/genric/call/DEMO.STANDALONE.PING` 等接口验证。当前入口/管理接口/页面均有源码实现，运行期结果需在开发者实机环境复核。

### 1.7 多来源路由与数据处理器详解

**定位**：`common.provider` 多来源路由让**同一接口的本地 Spring Bean 与远端 Dubbo 服务实例**统一被发现、按 `business`/`version` 坐标寻址，并支持跨来源**全量枚举**；`ITableDataHandler` 是这条机制上的数据处理业务样板，用于跨微服务盘点数据处理器并处理 CSV 表格数据。完整用法见 [多来源路由使用指南](object-provider-usage-guide.md)、[注册中心实现指南](registry-center-implementation-guide.md)、[quick-start/09](quick-start/09-provider-routing-and-data-handler.md)。

#### 1.7.1 核心概念与名称对齐

> 注意：当前源码**没有** `IDataHandler` 接口或 `@RouteMeta` 注解。对应物为 `ITableDataHandler`、`IRouteMeta`（接口）与 `@RoutingRef`（字段注解）。

| 概念 | 源码/入口 | 说明 |
|------|-----------|------|
| 实例自述坐标 | [`IRouteMeta`](../common/src/main/java/com/tbs/common/provider/IRouteMeta.java) 的 `InstanceMeta getMeta()` | `InstanceMeta` 含 `business`、`version`、`classFullName`、`nodeId`；本地实现覆写 `getMeta()` 声明坐标；**接口而非注解** |
| 字段装配注解 | [`@RoutingRef`](../common/src/main/java/com/tbs/common/provider/annotation/RoutingRef.java) | 标注在接口字段上，按 `business`（支持 `${...}` 占位符）、`version`、`coordinator`、`noProvider` 由装配器在初始化前注入代理；字段类型必须是接口且不能为 `final`；**不要叠加 `@Resource`/`@DubboReference`** |
| 多来源注册中心 | [`IRegistryCenter`](../common/src/main/java/com/tbs/common/provider/IRegistryCenter.java) + `IRegisterContributor`（`spring` / `dubbo` 两个贡献者） | `getAllContributors()` 返回贡献者链（本地 `spring` 优先、远端 `dubbo` 兜底）；`getInstanceProxy(type, business, version, coordinator)` 取首命中；`contributor.getAllInstanceByTypeAndBusinessAndVersion(...)` 枚举该来源全部实例；`InstanceProxy` 带实例、坐标、接口名与来源贡献者 |
| 无提供者处理 | 默认 `LoggingNoProviderHandler`；可换 `ErrorThrowNoProviderHandler` | 默认只打 warn 并返回 `null`（基本类型返回默认值）；`ErrorThrowNoProviderHandler` 抛带接口/坐标的 i18n 业务异常，适合“缺提供者必须立刻暴露” |
| 路由协调器 | `IRouteCoordinator.Default`（全接受）等 | 对贡献者检出的候选做最终裁决（如包前缀过滤）；优先级仍由贡献者链顺序承担 |
| 配置开关 | `tbs.common.object-provider.enable`（默认 `true`）、`tbs.common.object-provider.dubbo-discovery-enabled`（默认 `true`） | 总开关关闭后代理不装配、字段为 `null` 且依赖 `IRegistryCenter` 的类启动失败；关闭 Dubbo 发现则仅本地来源；`dubbo-timeout`/刷新间隔属性已定义但未接线 |
| 全量盘点探针 | `GET /public/provider/contributors?type={接口全限定名}&business=&version=` | 位于 `PublicTestController`，`type` 为空默认 `ITableDataHandler`；返回 `contributorIds`、各来源 `count`/`instances` 与 `centerHit`；受 `app.gateway.enable-test-controller` 控制（本地默认 `pub` 启用），用于排查验证，勿作为业务接口依赖 |

**坐标来源与优先级（最容易踩坑）**：

- 本地 Spring Bean：坐标来自实现类 `IRouteMeta.getMeta()`；未实现时 `business/version` 为 `null`，只要 `@RoutingRef` 指定了 `business`/`version` 就不会命中；
- Dubbo 远端：默认取提供者 URL 的 `group`/`version`（`@DubboService(group=..., version=...)`）；实例若实现 `IRouteMeta`，枚举时调用一次 `getMeta()` RPC，返回的**非空**字段覆盖 URL 坐标；
- 两边坐标值必须一致才能互相兜底；首命中即返回（本地命中不会触发远端发现）；代理不缓存实例，实例替换/下线后下一次调用生效；远端来源无变更推送，快照空结果约 1 秒、非空约 5 秒刷新；**不适合要求实时上下线感知、事务性调用或离线必达的场景**；
- 需要**全量盘点**（查看某接口在各来源的全部实例或批量处理）时，用 `IRegistryCenter` 逐贡献者枚举，或用上述 `/public/provider/contributors` 探针。

#### 1.7.2 数据处理器（`ITableDataHandler`）与全量清单

[`ITableDataHandler`](../common/src/main/java/com/tbs/common/data/ITableDataHandler.java) 继承 `IRouteMeta`，方法：`getId()`、`getName()`、`void handle(TableData table)`、`default TableData getTemplate()`（返回 `null` 表示不提供模板）；默认 `getMeta()` 把 `business` 设为处理器 ID。`TableDataOperators` 提供 `summary` / `numericStats` / `sampleRows` 纯函数可组合使用。

| 内置处理器 | 来源 | 说明 |
|------------|------|------|
| `SimpleJsonLogDataHandler` | 本地 Spring Bean（app） | 将表格数据序列化为 JSON 输出日志 |
| `UserImportDataHandler` | 本地 Spring Bean（app） | 用户 CSV 导入：必需列 `userName`/`nickName`，可选 `password`/`remark`/`deptId`/`flag`；整批同事务、失败回滚；提供模板 |
| [`RemoteTableDataOperator`](../logging/logging-impl/src/main/java/com/tbs/logging/impl/RemoteTableDataOperator.java) | 远端 Dubbo（`logging-impl` 的 `LoggingServiceConfig` 以 `@Bean @DubboService` 导出 `ITableDataHandler`） | 在日志服务输出结构摘要、数值列统计与行采样；`getMeta()` 覆写为 `business="remote"`、`version="1.0"` |

[`TableDataHandlerRegistry`](../system/default-system-impl/src/main/java/com/tbs/app/data/TableDataHandlerRegistry.java) 负责跨来源发现与选择：

- `getAllHandlers()`：逐贡献者枚举 `ITableDataHandler`（`spring` 本地在前、`dubbo` 远端在后），即处理器**全量清单**的来源；
- `getHandler(id)`：先按坐标寻址（`business=id`）取首命中，未命中再回退到 `getAllHandlers()` 按 `getId()` 匹配（覆盖 `RemoteTableDataOperator` 这类坐标不等于 ID 的远端实现）；
- `getHandlerSource(id)`：返回命中来源 `spring` / `dubbo`。

HTTP 契约（[`PrivateDataHandleController`](../app/src/main/java/com/tbs/app/controller/privates/PrivateDataHandleController.java)，基路径 `/private/data`，登录且账号激活；按需登记 API 权限 type=3）：

| 方法 | 路径 | 说明 |
|------|------|------|
| GET | `/handler/list` | 全量处理器选项 `[{id, name}]`（本地 + 远端） |
| GET | `/handler/validate/{handlerId}` | 校验自定义 ID 是否可用，返回 `{available, source}`（`source` 为 `spring`/`dubbo`） |
| POST | `/handle/csv/{handlerId}` | 上传 multipart 文件字段 `file`；CSV 解析为 `TableData` → `handler.handle(table)` → 返回解析后的 `TableData`（`AjaxResult.data`） |
| GET | `/handler/template/{handlerId}` | 下载处理器 `getTemplate()` 生成的 CSV 附件（非 `AjaxResult`；无模板时报错） |

前端对应 `app-ui-vue/src/components/DataHandleUpload/`（`DataHandlePanel`、`PresetHandlerUploader`、`ResultDataTable`）与 `src/api/data-handle.js`。二开新增处理器：本地实现 `ITableDataHandler` 并 `@Component`（或模块 Bean）；跨进程由提供者模块以 `@Bean @DubboService` 导出，注册到同一 Nacos 后进入 `getAllHandlers()`；处理逻辑遵循 AssertUtil/i18n，ID 保持稳定。

**适用边界**：数据处理器用于表格数据导入/处理/统计类契约，**不是**通用分页查询接口（业务查询仍写 Controller+Service/`QueryEngine`）；当前 CSV 解析为内存中 `TableData`，超大文件需分批或另做流式方案；`handle` 返回 `void`，处理结果不会自动回写为接口返回值；需要跨服务事务/离线必达时不能依赖本能力。与 1.6 泛化 API 的区别：泛化 API 把**单个 Dubbo 方法**经配置暴露为 HTTP；`ITableDataHandler` 是**跨来源表格数据处理契约**，用于处理器全量发现与 CSV 处理。

## 2. 目录与模块约定

### 2.1 仓库顶层布局

| 位置 | 内容 | 约定 |
|------|------|------|
| `pom.xml` | 根聚合 POM：统一 Java 21、Spring Boot/Cloud/Dubbo/中间件版本与插件 | 新增 Maven 模块需加入 `<modules>` 并沿用依赖管理 |
| `app/` | 主应用运行包（控制器、启动类、配置装配、资源） | 只做接入与装配，业务优先落在业务/能力模块 |
| `web/`、`sql/`、`cache/`、`async/`、`common/`、`shared/`、`service-template/` 等 | 基础与技术能力模块 | 技术型模块遵循 `api`/`impl` 拆分；业务依赖契约层 |
| `system/`、`dic/`、`logging/`、`dynamic-view-route/`、`script-engine/`、`oss/`、`push-mod/`、`mq-mod/`、`cdc-mod/` 等 | 业务/中间件能力模块 | 能力契约放 `*-api`，实现放 `*-impl` 或模块内实现子模块 |
| `app-ui-vue/` | Vue 2 管理后台 | 目录与组件约定见 2.4 与 [05 规范](guideline/05-前端开发规范.md) |
| `sdk/`、`sdk-csharp/` | 第三方客户端 SDK | 独立于主应用运行期；能力边界见[第 6 章](#6-第三方开发者接入路径) |
| `dubbo-go-starter/`、`dubbo-db-demo/` | 独立 Go module | 不纳入 Maven 构建；仅 dubbo TCP + hessian2 |
| `etc/docker/`、`etc/sql_file/` | 本地依赖 Compose 与初始化/升级 SQL | 新增依赖服务写入 Compose；初始化 SQL 放 `etc/sql_file/` |
| `docs/` | 规范分册、专题文档、quick-start、发布说明 | 文档变更随代码提交；模块行为变化同步模块 README |

### 2.2 Maven 分层与依赖方向

```
业务/应用模块（app / system / dic / logging / ...）
        │ 依赖
        ▼
技术实现模块（*-impl / 方言实现 / 中间件适配）
        │ 依赖
        ▼
技术契约模块（*-api）+ 基础层（common / shared / async / sql-api / web-api / service-template）
```

规则：

1. 技术型模块必须拆分契约与实现；`api` 不得依赖具体中间件客户端（如 Redisson、RabbitMQ 客户端），实现依赖 `api`；
2. `api` 禁止反向依赖 `impl`，`impl` 之间避免环依赖，必要时通过 `api` 接口解耦；
3. 业务模块优先依赖 `api`，仅在启动/装配处引入 `impl`；主应用 `app` 聚合所需实现；
4. 新增独立部署边界（独立服务/独立伸缩）才拆新运行模块，否则优先在现有模块内扩展，避免过度拆分。

### 2.3 后端目录与包约定

| 位置 | 应放内容 | 不应放内容 | 权威说明 |
|------|----------|------------|----------|
| `app/src/main/java/com/tbs/app/controller/publics` | `/public/**` 免认证接口 | 需要登录的业务管理接口 | [04 规范 4.1](guideline/04-接口设计与上线规范.md) |
| `app/src/main/java/com/tbs/app/controller/privates` | `/private/**` 需认证接口（含 `admin` / `dev` 等管理接口） | 业务规则与 Mapper 直接调用 | [04 规范 4.1](guideline/04-接口设计与上线规范.md) |
| `*/form`、`*/vo`、`app` 的 Form/VO | 前端入参 Form、出参 VO，带 `@Schema` | 直接暴露 Entity/敏感字段 | [03 规范](guideline/03-功能模块开发规范.md)、[04 规范](guideline/04-接口设计与上线规范.md) |
| 业务模块 `service` / `service/impl` | 业务校验、编排、事务、缓存、跨服务调用 | 感知 HTTP request/response 或返回 `AjaxResult` | [03 规范 3.1](guideline/03-功能模块开发规范.md) |
| `shared/shared-pojo` 或模块 `*-api` | Entity、Q 查询条件、共享枚举/常量 | 仅前端展示用字段滥用进实体 | [03 规范](guideline/03-功能模块开发规范.md)、[crud-default-capabilities.md](crud-default-capabilities.md) |
| `sql` 相关契约/实现与业务 Mapper | `QueryEngine` 查询、`GenericMapper` 通用 CRUD、SQL 方言实现 | 业务判断、手写重复 SQL | [sql/README.md](../sql/README.md) |
| `*/src/main/resources/i18n` 或模块资源 | `messages-{module}.properties` 与 `messages-{module}_en_US.properties` | 代码中硬编码用户可见文案 | [i18n 实现说明](i18n-implementation-guide.md) |
| `*/src/main/resources` | `application*.yml`、模块自动装配配置、资源文件 | 真实生产密钥/密码 | [06 规范](guideline/06-部署与运维规范.md) |

包组织遵循“按职责分包、包名全小写语义化”：包内类过多或出现明显职责聚类时拆分子包；避免平铺大包与无语义单类包（细则见 [02 规范 2.1.2](guideline/02-中间件模块开发规范.md)）。

### 2.4 前端目录约定（`app-ui-vue`）

| 路径 | 职责 | 约定 |
|------|------|------|
| `src/api/{biz}.js` | 按业务域封装后端接口 | 统一经 `src/utils/request.js`；禁止业务代码直接 import axios |
| `src/components/` | 可复用公共组件（按组件名建目录，`index.vue` 入口） | 页面不得被其他页面 import；通用能力放组件 |
| `src/views/` | 页面组件，对应动态路由 `component` 路径 | 页面路径与后端下发的路由配置一致 |
| `src/router/`、`src/permission.js` | 静态路由、动态路由加载与路由守卫 | 动态菜单由后端路由配置驱动，不写死菜单 |
| `src/store/` | Vuex 模块（用户、权限、表单配置等） | 全局状态集中管理 |
| `src/mixins/`、`src/utils/` | 通用逻辑（含 `ResponsiveMixin`、请求封装等） | 可复用逻辑不放页面内 |
| `src/i18n/` | 前端国际化资源 | 所有界面文案使用 `$t()` |
| `src/settings.js` | 全局常量（后端地址、token 头、错误码表、推送配置等） | 错误码新增时与后端/文档同步 |
| `vue.config.js` | 开发服务端口与代理 | 当前 `/api` 代理到 `src/settings.js` 的 `backend`（默认 `http://127.0.0.1:8083`） |

技术栈基线：Vue 2.6.10、Element UI 2.15.14、Vuex 3.1.0、Vue Router 3.0.6、vue-i18n ^8.28.2、Axios 0.18.1、Vue CLI 4.4.4（以 [package.json](../app-ui-vue/package.json) 为准）；禁止混用 Vue 3 语法与其它 UI 框架。

### 2.5 配置与文档位置

- 依赖服务编排：`etc/docker/docker-compose.yml`；数据库初始化/升级脚本：`etc/sql_file/`（如 `nacos_config.sql`、`xxl-job/xxl_job_init.sql`、`app_system.sql`）。
- 应用配置：`app/src/main/resources/application.yml` + `application-{tbs,db,redis,mq,log}.yml`，生产敏感项交 Nacos 配置中心（发布流程见 [06 规范](guideline/06-部署与运维规范.md)）。
- 文档：规范分册在 [docs/guideline/](guideline/01-项目总览.md)，专题指南在 [docs/](crud-default-capabilities.md) 根目录，快速上手在 [docs/quick-start/](quick-start/README.md)，版本变更在 [docs/release/](release/v1.8-release-notes.md)，各模块说明在各模块 `README.md`。修改模块行为时同步模块 README；新增重要约定先更新 [DEVELOPMENT_GUIDELINE.md](../DEVELOPMENT_GUIDELINE.md) 再落地代码。

## 3. 编码与开发规范摘要

> 以下为二开高频规则的快速索引；完整条款与反例见各分册和 [DEVELOPMENT_GUIDELINE.md](../DEVELOPMENT_GUIDELINE.md)，评审按 [07 检查清单](guideline/07-Code-Review检查清单.md) 执行。

### 3.1 全局铁律（18 条速览）

| 类别 | 规则要点 | 详细出处 |
|------|----------|----------|
| 语言 | 后端主体统一 Java（禁止新增 Kotlin）；Go 仅允许 `dubbo-go-starter`/`dubbo-db-demo` 及同类独立 Go module | [总纲铁律 1](../DEVELOPMENT_GUIDELINE.md)、[02 分册](guideline/02-中间件模块开发规范.md)、[03 分册](guideline/03-功能模块开发规范.md) |
| 注释 | 类与公共方法使用块注释（说明 + `@param`/`@return` + `@author`）；禁止行尾注释；简单代码不加注释 | [总纲铁律 2](../DEVELOPMENT_GUIDELINE.md)、[07 清单 7.2](guideline/07-Code-Review检查清单.md) |
| 断言异常 | 业务校验统一 `AssertUtil.isTrue(...).i18n("key").params(...).errorLevel(...).throwIt()`；禁止 `.message(...)` 与直接 `throw new FormattedRuntimeException` | [总纲铁律 3](../DEVELOPMENT_GUIDELINE.md)、[02 分册](guideline/02-中间件模块开发规范.md)、[03 分册](guideline/03-功能模块开发规范.md) |
| 国际化 | 用户可见文案全部走 i18n：后端 key + `messages-{module}.properties` 中英双语，前端 `$t()`；新增/修改 key 同步双语资源 | [总纲铁律 4](../DEVELOPMENT_GUIDELINE.md)、[i18n 实现说明](i18n-implementation-guide.md) |
| 配置 | `@ConfigurationProperties` Property 类集中管理配置，模块提供 `tbs.{module}.enable` 总开关；禁止散落 `@Value` | [总纲铁律 5](../DEVELOPMENT_GUIDELINE.md)、[02 分册](guideline/02-中间件模块开发规范.md) |
| 职责边界 | Controller 只做接入、参数兜底与 Form↔Entity 组装；业务校验/编排/事务在 Service；Mapper 只做数据访问 | [总纲铁律 6](../DEVELOPMENT_GUIDELINE.md)、[03 分册 3.1](guideline/03-功能模块开发规范.md) |
| 模块拆分 | 技术型模块 `api`/`impl` 分离；`web` 已按功能域拆为 `web-api` + 五组 api/impl | [总纲铁律 7](../DEVELOPMENT_GUIDELINE.md)、[02 分册 2.1.1](guideline/02-中间件模块开发规范.md)、[web/README.md](../web/README.md) |
| 响应与分区 | 所有 HTTP 接口返回 `AjaxResult{code,message,data}`；`/public/**` 免认证、`/private/**` 必须认证；私有控制器放 `controller/privates` | [总纲铁律 8-9](../DEVELOPMENT_GUIDELINE.md)、[04 分册](guideline/04-接口设计与上线规范.md) |
| 评审前置 | MR 合并前必须通过 07 检查清单并给出静态核查结论 | [总纲铁律 10](../DEVELOPMENT_GUIDELINE.md)、[07 清单](guideline/07-Code-Review检查清单.md) |
| 契约兼容 | 公共契约（api/Dubbo/对外 Service）禁止直接改旧签名/语义；新增方法承载新逻辑，旧方法标 `@Deprecated` | [总纲铁律 11](../DEVELOPMENT_GUIDELINE.md)、[04 分册](guideline/04-接口设计与上线规范.md) |
| 分包 | 按单一职责归入语义化包；禁止平铺大包与过度拆分 | [总纲铁律 12](../DEVELOPMENT_GUIDELINE.md)、[02 分册 2.1.2](guideline/02-中间件模块开发规范.md) |
| 缓存常量 | `@Cacheable` 等 `cacheNames/value` 必须引用 `CacheNamesConstants`/`CacheKeyConstants`，禁止魔法值 | [总纲铁律 13](../DEVELOPMENT_GUIDELINE.md)、[cache/README.md](../cache/README.md) |
| 数据库边界 | 唯一性/非空/默认值/外键/级联/状态合法性一律业务层校验；禁止依赖 DB 约束/触发器兜底 | [总纲铁律 14](../DEVELOPMENT_GUIDELINE.md)、[03 分册 3.3.3](guideline/03-功能模块开发规范.md) |
| 索引 | 索引必须由真实查询驱动，只能声明在实体 `@Table(indexes=...)`；禁止任何唯一索引；状态类字段保留单列索引；变更查询/实体时重新校验 | [总纲铁律 15](../DEVELOPMENT_GUIDELINE.md)、[03 分册 3.3.4](guideline/03-功能模块开发规范.md) |
| 工具类 | Hutool 字符串/集合/Bean/Spring/日期等能力统一走 `com.tbs.common.util` 项目封装，禁止直接 `import cn.hutool.**`；对外签名不暴露 Hutool 类型 | [总纲铁律 16](../DEVELOPMENT_GUIDELINE.md)、[02 分册 2.7](guideline/02-中间件模块开发规范.md) |
| 默认能力优先 | 标准 CRUD 用 `AbstractCrudController` + 服务模板；前端列表优先 `QuickUseManagementView` + `DynamicForm` + `DynamicTable`；扩展优先配置/props/插槽/钩子/`super.*` | [总纲铁律 17](../DEVELOPMENT_GUIDELINE.md)、[CRUD 默认能力指南](crud-default-capabilities.md) |
| JSON/序列化 | 应用级 JSON 走 `JsonUtils` / Boot 唯一 `jacksonObjectMapper`；跨进程/持久化以 `ITransformer`/类型化载荷信封统一 | [总纲铁律 18](../DEVELOPMENT_GUIDELINE.md)、[类型化载荷序列化说明](typed-payload-serialization-guide.md) |
| AI 协作 | AI 仅做静态校验（对照 07 清单），不主动执行编译/构建/lint、不主动新增测试/自检代码；运行期验证由开发者实机完成 | [总纲「AI 辅助开发使用说明」](../DEVELOPMENT_GUIDELINE.md)、[07 清单 7.1](guideline/07-Code-Review检查清单.md) |

### 3.2 后端接口与 CRUD 规范

1. 业务 Controller 继承 `BaseController` 并覆写 `getBusinessName()`（操作日志标识）；OpenAPI 注解组合齐全：类 `@Tag`、方法 `@Operation` + `@ApiResponse`、入参 `@Parameter`、`@AjaxResponseType` 声明 `data` 实际类型（按真实运行类型声明，不照抄已知偏差）。
2. 返回统一走 `successResult(data)` / `errorResult(...)`，禁止手工 `new AjaxResult` 或返回裸对象。
3. 标准 CRUD 必须继承 `AbstractCrudController<T,K,Q>`（位于 `system-api` 的 `com.tbs.app.web`），复用四个模板方法（`get`/`save`/`delete`/`query`），不手写完整 CRUD 流程；不满足时覆写并调用 `super.*` 或新增领域端点，在 MR 说明理由。
4. 分页参数固定 `pageNum` / `pageSize`（query），响应包络为 `PageVO<T>{total,data}`；复杂查询通过 Q 条件对象与 `QueryEngine` 表达。
5. 权限注解最低要求 `@PreAuthorize("@preAuthUtils.accountActived")`，管理操作按需使用更严格权限；新增菜单/API/数据权限点在权限管理中登记（API type=3、菜单 type=1、数据 type=2）。
6. 错误码统一遵循 200/401/403/405/468/500/601/701 语义；新增错误码必须同步后端定义、前端 `settings.js` 与 [04 分册错误码表](guideline/04-接口设计与上线规范.md)。405/401 触发未登录/会话失效处理（前端先尝试无感刷新，失败重新登录）；468 为刷新失败/需重登（前端与 SDK 直接引导重新登录）。

### 3.3 实体、数据访问与索引

- 实体实现 `IBaseEntity<Long>`，显式 `@Column` 蛇形映射，主键用项目统一 `@SqlAutoValue` 策略；逻辑删除用 flag + `@LogicDeleteEntity`；状态/枚举字段写清含义并保留单列索引。
- 查询优先 `QueryEngine` / `GenericMapper`；逻辑删除实体不得绕过过滤调用 `GenericMapper.select*`/`delete*`。
- 索引规则：至少一处真实查询使用；声明在 `@Table(indexes=...)` 并在 `etc/sql_file/` 同步增量脚本；禁止唯一索引；状态类字段必建单列索引；能合并的索引合并（等值列在前、范围/排序列在后）；删除索引只给建议不主动 `DROP`。
- 启动期 `jkit.sql.auto`（`mode: update`）便于开发自动补表/列/索引；**生产建议 `JKIT_SQL_AUTO_ENABLED=false` 并以迁移脚本管理表结构**，不对已有列做隐式类型变更。
- 数据库本身不承担业务规则（唯一约束、非空、默认值、外键、级联、触发器等都不作为校验兜底）。

### 3.4 缓存、MQ、事件、推送与序列化

| 领域 | 规范要点 | 参考 |
|------|----------|------|
| 缓存 | `@Cacheable` 等必须使用 `CacheNamesConstants` 常量；TTL/多级缓存按模块配置；写操作缓存失效在事务提交后执行（服务模板已封装）；读缓存注意本地/跨节点失效语义 | [cache/README.md](../cache/README.md) |
| MQ v2 | 业务依赖 `mq-api` 契约；负载格式与消息头（`payloadType`/`payloadFormat`）必须齐全；记录器按上下文解析；不把重试扫描塞进存储层实现 | [mq-v2-design-outline.md](mq-v2-design-outline.md)、[mq-mod/README.md](../mq-mod/README.md) |
| 事件/脚本 | 新增业务事件、自定义触发器/动作遵循 `script-engine` 契约；动作校验与条件评估分离 | [script-engine-event-orchestration.md](script-engine-event-orchestration.md) |
| 推送 | 长连接只推信令，正文通过消息中心接口拉取；协议帧与端点以 [push-usage-guide.md](push-usage-guide.md) 为准 | [push-mod/README.md](../push-mod/README.md) |
| 序列化 | 不启用 Jackson 全局 default typing；HTTP/前端契约不携带类型信封；内部 profile（MQ 负载、Redis 值、CacheUtils）统一走类型化载荷；不自行 `new ObjectMapper()` | [typed-payload-serialization-guide.md](typed-payload-serialization-guide.md) |

### 3.5 前端规范要点

1. 统一使用 `src/utils/request.js` 发起请求，禁止自建 axios 实例；分页参数走 query（`params`），复杂条件走 `data`，函数带完整 JSDoc。
2. 页面放 `views/`，公共能力放 `components/`；新增业务域 API 放 `src/api/{biz}.js`；页面不得被其他页面 import。
3. 界面文案统一 `$t()`；中英文案同步维护；禁止硬编码用户可见文案。
4. 动态路由/菜单由后端下发并配合 `permission.js` 与 `store` 权限数据；按钮权限使用项目权限指令/编码与后端接口权限对齐。
5. 响应式适配统一使用 `ResponsiveMixin`/项目已有的 `@container`/`@media` 约定，组件内不自行判定设备档位（细节见 [05 规范 5.8](guideline/05-前端开发规范.md)）。
6. 代码风格遵循 ESLint（无分号、单引号、2 空格缩进、`===`、禁尾逗号、禁 debugger），提交前通过 lint（命令以实际 `package.json` 为准；AI 不主动执行）。

## 4. 协作与交付流程

### 4.1 功能交付动线

| 阶段 | 关键动作 | 产出/验收 | 依据 |
|------|----------|-----------|------|
| 1. 需求与边界 | 明确功能归属模块、是否标准 CRUD、是否涉及跨服务/表结构/第三方 | 模块落点与方案取舍说明（是否复用默认能力） | 本文[第 5 章](#5-二次开发实现路径与选型建议) |
| 2. 契约设计 | 确定 URL 分区、HTTP 方法、Form/VO 字段、分页、错误码、权限点、i18n key | 接口契约（OpenAPI 注解齐全，Knife4j 自检） | [04 规范 4.1-4.5](guideline/04-接口设计与上线规范.md) |
| 3. 实现 | 后端按 Controller→Service→Mapper/QueryEngine→Entity 分层；前端按 API 封装→页面/组件；同步中英文案 | 代码符合 07 清单，无硬编码文案/密钥 | [07 清单](guideline/07-Code-Review检查清单.md) |
| 4. 权限与菜单 | 登记菜单（type=1）、API 权限（type=3）、按钮权限编码，并给角色授权 | 未授权用户看不到菜单/按钮，直接调用未授权接口被拒绝 | [04 规范 4.4](guideline/04-接口设计与上线规范.md) |
| 5. 联调与自测 | 本地开发代理 `/api` 联调；验证成功与错误分支；确认 405/468 会话流程 | 开发者实机完成核心路径 + 至少一个错误分支自测 | [07 清单 7.1](guideline/07-Code-Review检查清单.md) |
| 6. 评审与合并 | 按 07 清单逐项自检；契约变更确认兼容；MR 说明动机与影响面 | 评审通过（含 AI 静态核查结论）；分支合入主分支 | [贡献指南](../README.md)、[07 清单](guideline/07-Code-Review检查清单.md) |
| 7. 构建与发布 | 后端 Jenkins 构建 `app/target/*.jar`；前端 `npm run build:prod` → `dist/` 经 Nginx 发布；Nacos 配置核对；验证版本探针与核心链路 | 构建成功、服务注册 Nacos、`/public/gateway/version` 返回预期版本、核心链路冒烟通过 | [06 规范](guideline/06-部署与运维规范.md) |
| 8. 文档与记录 | 行为变化同步模块 README/相关文档；重要约定先更新总纲与分册并记录变更 | 文档与代码一致、链接可达、最后更新时间已更新 | [DEVELOPMENT_GUIDELINE.md](../DEVELOPMENT_GUIDELINE.md) |

### 4.2 变更与兼容原则

- **公共契约**：优先新增方法/字段；旧方法标 `@Deprecated(forRemoval = true)` 并注明替代与移除计划；禁止直接修改旧签名或语义，除非已确认所有调用方切换（[总纲铁律 11](../DEVELOPMENT_GUIDELINE.md)）。
- **前后端/错误码**：接口路径、字段语义变化需前后端同版本发布或保留兼容字段；错误码新增三处同步（后端 `AjaxResult` 定义、前端 `settings.js`、[04 分册错误码表](guideline/04-接口设计与上线规范.md)）。
- **版本标识**：`/public/gateway/version` 暴露 `version` 与 `versionCode`（约定 `major*10000+minor*100+patch`）；兼容判定以 `versionCode` 为准，构建注入与覆盖方式见 [v1.8 发布说明](release/v1.8-release-notes.md) 与 `application.yml`。
- **表结构**：开发环境可用 `jkit.sql.auto` 的 `update` 快速补结构；上线走 `etc/sql_file/` 增量脚本，生产关闭自动建表，不对已有列做隐式类型变更。
- **第三方接口/SDK**：以现有端点和响应结构为准，遵循 [04 规范](guideline/04-接口设计与上线规范.md)；Java/C# SDK 能力边界与版本对齐见 [sdk/README.md](../sdk/README.md)、[sdk-csharp/README.md](../sdk-csharp/README.md)。

## 5. 二次开发实现路径与选型建议

### 5.1 总体取舍原则

1. **默认能力优先**：项目已提供的默认能力（标准 CRUD、服务模板、前端动态表单/表格、通用响应、断言/i18n、SQL 引擎、缓存/MQ 契约）能覆盖就复用，不重复造轮子；
2. **最小改动落点**：只改必要模块，优先配置、props、插槽、钩子或覆写 `super.*`；确需新增能力时按模块边界组织，不引入无关抽象；
3. **契约不动、实现可换**：依赖 `*-api` 契约；切换实现或新增方言/适配器通过实现模块/自动装配扩展，避免改业务代码；
4. **可验证再交付**：每个场景先定义验收结果（页面能操作、接口返回正确结构、未授权被拒、i18n 双语显示、[CR 清单](guideline/07-Code-Review检查清单.md)通过）。

### 5.2 场景决策表

| 场景 | 推荐路径 | 关键类/组件 | 何时不走默认路径/取舍 |
|------|----------|-------------|------------------------|
| **同一接口多来源实现（本地优先/按 business 或 version 切换）** | 本地实现 `IRouteMeta.getMeta()` 声明坐标、远端标准 `@DubboService(group/version)`（或实现 `IRouteMeta`）；字段用 `@RoutingRef` 按坐标注入代理，不叠加 `@Resource`/`@DubboReference`；运行时全量盘点注入 `IRegistryCenter` | `IRouteMeta`、`InstanceMeta`、`@RoutingRef`、`IRegistryCenter`、`ErrorThrowNoProviderHandler`；详解 [1.7 节](#17-多来源路由与数据处理器详解) | 坐标必须两边一致；本地未实现 `IRouteMeta` 且 `@RoutingRef` 指定 `business` 永不命中；默认 `noProvider` 只告警返回 `null`，缺提供者必须失败用 `ErrorThrowNoProviderHandler`；无实时事件、快照秒级延迟；不保证事务/离线必达 |
| **跨服务全量数据处理器 / CSV 导入** | 实现 `ITableDataHandler`（本地 `@Component` 或远端 `@Bean @DubboService`）；处理器选择走 `TableDataHandlerRegistry`，HTTP 使用 `/private/data/handler/list`、`/validate/{handlerId}`、`/handle/csv/{handlerId}`、`/handler/template/{handlerId}`；前端用 `DataHandleUpload` 组件 | `ITableDataHandler`、`TableDataHandlerRegistry`、`PrivateDataHandleController`、`TableDataOperators`、`DataHandleUpload`；详解 [1.7 节](#17-多来源路由与数据处理器详解) | 仅用于表格数据导入/处理契约，不是通用分页查询；当前 `TableData` 内存解析，超大文件需分批；`handle` 返回 void，不自动返回处理结果；`handlerId` 保持稳定；跨远端发现依赖同一 Nacos 与 provider 开关 |
| **已有微服务方法转 HTTP 接口** | 配置泛化 API：登记 `sys_generic_api`（接口/方法/`business`/`need_auth`/预认证）与 `sys_generic_api_param`（顺序/名称/擦除类型/必填/示例），调用 `/public 或 /private/genric/call/{apiId}`；不写 Controller、不发接口 jar | `GenericApiConfigLoader`、`GenericArgumentAssembler`、`ConfiguredGenericApiInstance`、`GenericReferenceHolder`、`AbstractGenericInvokeController`；详见 [1.6 节](#16-微服务转-http-接口泛化-api详解) | 仅适合**单方法直出**；需要多接口编排/聚合、状态机、复杂校验或返回结构整形时写 `app` Controller+Service；`business` 必须匹配提供者 group（空仅匹配无 group，`*` 不限）；`need_auth=true` 只能走 `/private`；新接入禁用旧 `/invoke` |
| 标准后台管理 CRUD（列表/新增/编辑/删除/分页） | 后端继承 `AbstractCrudController` + `IServiceTemplate`/`AbstractLogicDeleteFullFeatureServiceTemplate` + `Q` 条件；前端用 `QuickUseManagementView` + `DynamicForm(WithApi)` + `DynamicTable` | `AbstractCrudController`（`com.tbs.app.web`）、`IServiceTemplate`、`QuickUseManagementView`、`DynamicForm`、`DynamicTable` | 若业务包含复杂状态机/多表聚合/非标准交互，再覆写部分模板方法并 `super.*`，或新增领域端点；不要手写完整 CRUD 四件套 |
| 非标准业务接口（状态切换、批量操作、聚合查询、跨服务编排） | Controller 继承 `BaseController`，定义领域端点；Service 承载校验/事务/编排；Form/VO + `AssertUtil` + i18n + OpenAPI 注解 | `BaseController`、`AssertUtil`、`IQueryEngine`、`@PreAuthorize` | 若只是增加一个查询条件或小字段差异，优先扩展 Q/Form 并复用 CRUD，避免另起一套接口 |
| 数据表/实体/索引变更 | Entity 放 `shared-pojo` 或业务 `*-api`，显式 `@Column`；`@Table(indexes=...)` 声明索引；增量脚本放 `etc/sql_file/` | Entity、`@Table`、`@LogicDeleteEntity`、`QueryEngine`、`GenericMapper` | 变更频繁/上线窗口严格时关闭开发式自动建表，采用 SQL 迁移；唯一索引方案必须改为“业务判重 + 普通索引/锁” |
| 新增业务模块（后台系统能力） | 优先落在 `system`（默认实现）或现有业务模块；接口契约放 `*-api`，实现放 `*-impl`；在 `app` 装配依赖 | 模块 `api`/`impl`、`@ConfigurationProperties`、`tbs.{module}.enable` | 只有当具备独立部署、独立扩缩容或强隔离需求时才拆新运行服务（如 `dic`/`logging`/`cdc-service` 模式），否则避免过早微服务化 |
| 新增技术能力/接入新中间件 | 在既有技术模块扩展，遵守 `api`/`impl` 拆分与依赖方向；提供 `@EnableTbs{Feature}` 或 Spring Boot 自动装配 + 开关配置；不反改 `api` 依赖 | `api`/`impl` 子模块、`@ConfigurationProperties`、自动装配/启用注解 | 单次业务定制优先封装在业务模块，不急于沉淀通用框架；通用能力需补模块 README 与测试/验收说明 |
| 前端新页面/管理功能 | `views/` 新增页面 + `api/{biz}.js` + 后端下发菜单/路由；表单/列表优先复用 `DynamicForm*`/`DynamicTable`/`QuickUseManagementView`；文案走 `$t()`；响应式用公共 mixin | `src/utils/request.js`、`src/api/*`、`src/views/*`、`src/components/*`、`src/i18n/*` | 需要复杂交互或非标准布局时可在通用组件外侧包一层业务容器，不要把可复用逻辑复制进页面 |
| 定时/后台任务 | 实现批量/JSON 任务处理器并接入 `xxl-job-mod`；由调度中心配置触发；依赖 `@UseXxlJob` | `IBackgroundJob`、JSON 任务执行器、XXL-Job 控制台配置 | 不新增进程内定时线程替代统一调度；单实例/短周期任务需评估并发与幂等 |
| 消息队列/事件/推送/缓存/脚本 | 按契约选用 `mq-api` + RabbitMQ 实现、script-engine 事件编排、push-mod SSE/WS、cache 模块；配置开关与主题/上下文按现有约定 | `IMqMessageProducer`、`IEventReporter`/`IEventOrchestrator`、push 模块端点、`CacheNamesConstants` | 不绕过契约直接绑定某中间件客户端到业务代码；推送正文走拉取接口，不把大载荷塞进长连接 |
| 第三方客户端或轻量 RPC 接入 | 按语言和场景选择 REST + SDK（Java/C#）或 Go 轻量提供者；详见[第 6 章](#6-第三方开发者接入路径) | `TbsClient`、`TbsSdkClient`、`dubbo-go-starter` | 需要完整业务能力走平台 API/扩展 `app`；Go 提供者仅适合少量简单方法 RPC，不承载 Spring 生态能力 |

### 5.3 推荐落地的二开顺序

1. 先看 [quick-start/05-first-business-feature.md](quick-start/05-first-business-feature.md) 与 [crud-default-capabilities.md](crud-default-capabilities.md)，确认所选场景是否命中标准 CRUD / 默认表单表格能力；
2. 再读 [03 规范](guideline/03-功能模块开发规范.md)（后端分层/实体/断言）与 [04 规范](guideline/04-接口设计与上线规范.md)（接口/权限/错误码/上线）；
3. 前端对照 [05 规范](guideline/05-前端开发规范.md) 确认组件、请求封装、国际化和响应式；
4. 涉及缓存/MQ/事件/推送/序列化时，先读对应[专题文档](crud-default-capabilities.md)与模块 README 的“契约/用法/限制”章节，再动手；
5. 完成后按 [07 检查清单](guideline/07-Code-Review检查清单.md) 自检，并同步更新模块 README/相关文档。

### 5.4 常见选型对比

| 决策点 | 方案 A（推荐默认） | 方案 B（何时选择） | 取舍提示 |
|--------|-------------------|-------------------|----------|
| 标准 CRUD 实现 | 继承 `AbstractCrudController` + 服务模板 | 手写 Controller/Service 全流程 | A 获得统一审计、事务、逻辑删除、分页、i18n 与默认前端能力；B 仅在流程完全不匹配时局部覆写/新增端点，成本是重复实现与代码评审负担 |
| 数据访问 | `QueryEngine` DSL / `GenericMapper` | Mapper XML/手写 SQL | A 类型安全、自动填充/逻辑删除/多方言；复杂报表/特殊 SQL 可用 B，但不得引入数据库级业务约束 |
| 默认管理页面 | `QuickUseManagementView` + `DynamicForm`/`DynamicTable` | 完全自研页面与表格组件 | A 复用动态配置、查询/分页/响应式；特殊交互可在容器层包装，避免复制通用实现 |
| 权限校验 | `@PreAuthorize("@preAuthUtils.*")` + 权限点登记 | 接口内手写权限判断 | A 统一安全表达式、可登记可审计；避免绕过权限体系 |
| 缓存 | `@Cacheable` + `CacheNamesConstants` / 缓存模块能力 | 自行维护本地 Map/手写 Redis 缓存 | A 具备 TTL、多级、跨节点失效广播；自建缓存容易漏失效与一致性问题 |
| 跨服务通信 | 既有 Dubbo API/泛化调用；轻量 RPC 用 Go 提供者 | 新建独立 Spring Boot 服务或直接 HTTP 互调 | Go 提供者仅限少量简单方法、单二进制接入同一 Nacos；完整业务/Spring 生态能力仍走 Java 模块 |
| 客户端接入 | 官方 Java/C# SDK | 直接调用 REST API | SDK 封装登录、令牌、SSE、升级与错误码映射，减少重复适配；需自发控制长连接/业务定制时可直接按 [04 规范](guideline/04-接口设计与上线规范.md) 和 [push-usage-guide.md](push-usage-guide.md) 对接 |
| 同一接口多来源/全量盘点 | 本地实现 `IRouteMeta` + 远端 `@DubboService(group/version)`；字段用 `@RoutingRef`，全量枚举用 `IRegistryCenter` | 手写本地 Bean + `@DubboReference` 双套字段，或逐个遍历提供者 | A 统一坐标、本地优先/远端兜底、可全量盘点；B 逻辑分裂难以维护；需接受秒级发现延迟且不保障事务/离线送达 |
| 表格数据导入/处理 | `ITableDataHandler` + `/private/data/**` + `DataHandleUpload` | 为每个导入场景复制上传/解析/模板代码 | A 统一处理器发现（本地/远端）、模板与校验；B 重复实现；当前 `TableData` 内存解析，超大文件需另行流式处理 |
| 微服务方法暴露为 HTTP | 泛化 API 配置（登记接口/方法/group/入参，调用 `/genric/call/{apiId}`） | 写 `app` Controller + Service，或把内部方法直接裸露 | A：无需写 Controller/发接口 jar，天然复用统一响应、入口鉴权与预认证链，适合单方法直出；B：需要编排/聚合/复杂校验/返回整形时选；敏感方法必须 `/private` + 鉴权，非幂等接口注意全局 `retries=2` 影响 |

## 6. 第三方开发者接入路径

> 第三方接入先明确目标：**调用平台 API**、**在宿主应用里快速获得登录/推送/升级能力**、还是**用 Go 暴露少量轻量 Dubbo RPC**。不同目标对应不同入口与边界。

### 6.1 接入方式选择

| 你的环境/目标 | 推荐方式 | 不适合/注意 | 入口 |
|---------------|----------|-------------|------|
| 已有标准 Dubbo 微服务方法，想零改造以 HTTP JSON 暴露给第三方/低代码 | **泛化 API**：登记到 `sys_generic_api` + `sys_generic_api_param`，调用 `/public 或 /private/genric/call/{apiId}` | 仅单方法直出，不做编排/聚合；网关不持接口 jar、服务方不改代码；`business` 必须匹配提供者 group；参数类型按擦除 FQCN/基本类型关键字登记；`need_auth=true` 只能走 `/private`；旧 `/invoke` 仅兼容 | [quick-start/08-generic-api-http.md](quick-start/08-generic-api-http.md)、[1.6 节](#16-微服务转-http-接口泛化-api详解)、[泛化调用架构指南](generic-api-architecture-rethink.md) |
| Java 宿主应用（桌面/服务端/第三方后端）需要登录、消息中心、SSE 推送、应用升级 | **Java SDK** `sdk`（纯 OkHttp/Jackson/SLF4J，无 Spring） | 当前仓库版本为本地快照 `1.0-SNAPSHOT`（以 `sdk/pom.xml` 为准）；SDK 不实现刷新令牌，405/468 需宿主重新登录；应用升级仅检查+下载，不执行安装脚本 | [sdk/README.md](../sdk/README.md) |
| .NET 宿主（.NET Framework 4.6.2+ / .NET 6/8）需要同样能力 | **C# SDK** `sdk-csharp`（`netstandard2.0`） | 与 Java SDK 能力对齐；令牌为裸 token 头；405/468 触发 `SessionExpired` 由宿主重新登录 | [sdk-csharp/README.md](../sdk-csharp/README.md) |
| 任意语言/服务端只需调用平台业务 API | **REST API**：`/public/**` 免认证（登录等），`/private/**` 带 `Authorization` 头 | 遵守统一 `AjaxResult` 与错误码语义；生产关闭 Knife4j 文档；敏感凭据不入日志/代码 | [04 规范](guideline/04-接口设计与上线规范.md)、[app/README.md](../app/README.md) |
| 需要少量简单方法对外提供 Dubbo RPC、且不想建 Spring Boot 工程 | **Go 轻量提供者**：`dubbo-go-starter` 库 + `service.json` | 仅 `dubbo://`(TCP)+hessian2；无 i18n/断言/缓存/事务/数据库能力；不产出 `sys_generic_api` 登记；不提供容器/部署脚本；Java 侧泛化按 `interface#group` 匹配 | [go-dubbo-provider-guide.md](go-dubbo-provider-guide.md) |
| 需要完整平台业务能力/自定义后台功能 | 在仓库内扩展 `app` 与对应业务模块（见[第 5 章](#5-二次开发实现路径与选型建议)） | 不要在第三方进程复制业务表/绕过权限与审计；遵循 [07 清单](guideline/07-Code-Review检查清单.md) | 本文[第 5 章](#5-二次开发实现路径与选型建议) |

### 6.2 REST API 最小接入流程

1. **登录取令牌**：`POST /public/user/login/{grantType}`（密码登录为 `password`，请求体含 `username` / `password`，并带 `Accept-Language` 以返回对应语言文案）；返回 `AjaxResult`，`data` 中取令牌字段。旧 `/public/user/login`、`/public/user/refresh` 已标记废弃，以统一登录取代。
2. **调用私有接口**：请求头 `Authorization: <token>`（当前令牌为不透明串，前端/SDK 默认裸 token，不额外加 `Bearer`；以服务端令牌头配置为准）；分页接口使用 query 参数 `pageNum` / `pageSize`。
3. **理解响应与错误**：统一 `AjaxResult{code,message,data}`；成功码 200；401/403 未授权/无权限；405/468 会话失效/刷新失败（第三方客户端应引导重新登录；无感刷新依赖 HttpOnly Cookie，属 Web 端能力）；500 系统异常；601/701 为调试/通知信息。
4. **发现与调试接口**：本地默认 `http://127.0.0.1:8083/doc.html`（Knife4j；生产建议通过 `tbs.knife4j.enable=false` 关闭）；版本探测 `GET /public/gateway/version`。
5. **安全与边界**：凭据使用占位符并走环境变量/密钥管理；不将示例账号密码写入生产代码；接口权限需在服务端登记，不以隐藏按钮替代后端鉴权。

### 6.3 Java SDK 快速路径

- 依赖坐标：`com.tbs:sdk:1.0-SNAPSHOT`（版本以 [sdk/pom.xml](../sdk/pom.xml) 为准）；仅依赖 `okhttp`、`okhttp-sse`、`jackson-databind`、`slf4j-api`。
- 入口：`com.tbs.sdk.TbsClient`，`TbsClient.create(baseUrl)`（try-with-resources 自动释放连接）；`TbsClient` 组合 `login()`、`push()`、`sse()`、`update()` 等能域，登录后令牌由 `TokenManager` 自动注入请求。
- 能力：密码/企微/第三方授权登录与用户信息；推送消息中心（notify/list/unread/read/operate/chain）；SSE 订阅（签票、建连、心跳、换票重连）；应用升级检查与安装包下载。
- 边界：SDK 不实现刷新令牌；405/468 统一按需重登处理（`SdkReloginRequiredException` / `SessionExpiredListener`）；应用更新仅检查与下载，安装脚本执行/本地版本持久化由宿主或 [updater](../updater/README.md) 承担。
- 完整示例与配置项（`SdkConfig`/`PushOptions`）见 [sdk/README.md](../sdk/README.md)。

### 6.4 C# SDK 快速路径

- 工程：`sdk-csharp`（`netstandard2.0`，`TbsSdk.sln`）；根命名空间 `TbsSdk`。
- 入口：`new TbsSdkClient(new TbsSdkOptions { BaseUrl = "...", Language = "zh_CN", Timeout = TimeSpan.FromSeconds(30) })`；通过 `LoginAsync`、`Http.GetAsync` / `Http.PostAsync`、`StartPush`、`Messages`、`Update` 等调用。
- 能力与边界同 Java SDK：多授权登录、统一 `AjaxResult` 解包、错误码异常、SSE 推送与消息中心、升级检查与下载；405/468 触发 `SessionExpired` 由宿主重新登录。
- 完整示例与模型见 [sdk-csharp/README.md](../sdk-csharp/README.md)。

### 6.5 推送/SSE 与升级边界

- 推送协议：`POST /private/push/auth`（换一次性 `push-ticket` 与 `sessionId`）→ `GET /private/push/sse/connect?push-ticket=...`（下行 SSE，首帧 `hello` 带回 `sessionId`）→ `POST /private/push/sse/upload`（上行帧订阅/心跳等）；信令只表示“去拉消息”，正文由 `/private/push/message/list` 分页拉取，支持历史/未读/回执（详见 [push-usage-guide.md](push-usage-guide.md)）。
- 应用升级：公开检查 `POST /public/app-update/check`（或管理端检查路径），下载安装包由 SDK/宿主完成；Java 侧自动安装编排见 [updater/README.md](../updater/README.md)。
- 不提供的能力：第三方 SDK 不承担服务端推送编排、不替代业务后端权限校验；Go 提供者不承载平台核心业务与 Spring 生态能力。

### 6.6 Go 轻量提供者接入步骤

1. 确认场景符合“少量简单方法、接入现有 Nacos 与泛化调用”的定位，不承载业务核心规则与 Spring 生态能力；
2. 在独立 Go module 中引入 `dubbo-go-starter`（或直接参考 `dubbo-db-demo`），在 `service.json` 声明 `application`、`port`、`nacosAddress`、`services[].interface/version/group`、`methods[]`（方法名、擦除后的 `parameterTypes`/`returnType`）；Go 实现方法名/签名必须与契约一致；
3. 通过 `NACOS_ADDRESS`、`DUBBO_PORT` 注入环境地址（默认 `127.0.0.1:8848` / `20001`），`go build` 生成单二进制并与 `service.json` 同目录运行；不纳入 Maven/Jenkins，不产出容器/部署脚本；
4. 在 Dubbo Admin（默认 `:9600`）查看服务与方法签名并测试调用，或在 Java 侧通过既有泛化链路消费（`interface#group` 匹配；同名重载不受支持）；
5. 类型串使用擦除后的 JVM 类型名，POJO 注册与 SPI 导入约束严格按 [go-dubbo-provider-guide.md](go-dubbo-provider-guide.md) 执行，不要改回整包 SPI 导入或使用 Triple/IDL。

## 7. 复用、调整与借鉴边界

### 7.1 哪些设计适合直接复用

| 设计 | 复用理由 | 直接复用方式 |
|------|----------|--------------|
| 分层与契约隔离（Controller/Service/Mapper + `api`/`impl`） | 边界清晰，实现可替换，适合长期维护 | 新功能沿用分层与依赖方向，不跨层绕过服务 |
| 默认 CRUD 与服务模板 | 已封装事务、审计、逻辑删除、分页、缓存失效与默认错误处理 | 标准管理功能直接继承/使用，扩展先走钩子/`super.*` |
| 统一响应/断言/i18n/配置体系 | 前后端契约一致、错误可分级、文案可双语、配置有开关 | 使用 `AjaxResult`、`AssertUtil`、`i18n`、`@ConfigurationProperties`，不另建风格 |
| SQL 引擎与索引约束 | 类型安全查询 + 自动填充/逻辑删除 + 可核对索引 | 新查询优先 `QueryEngine`；索引按查询推导写在 `@Table` |
| 动态前端能力 | 表单/表格/管理页组件复用配置驱动与响应式适配 | 新管理页优先 `QuickUseManagementView`/`DynamicForm`/`DynamicTable` |
| 推送/MQ/缓存/序列化契约 | 厂商无关、记录驱动、提供明确边界与扩展点 | 依赖 `*-api`，接入现有实现，按[专题文档](#9-参考文档索引)约定使用 |
| 多来源路由与数据处理器 | 本地/远端实现统一寻址与全量盘点；表格数据导入处理有标准契约 | 多实现接口用 `@RoutingRef` + `IRouteMeta`（或 `IRegistryCenter` 编程式）；表格处理实现 `ITableDataHandler` 并走 `/private/data/**` |
| 第三方 SDK | 封装平台接入公共能力，不过度绑定宿主 | 根据语言选用 Java/C# SDK，按文档能力边界使用 |

### 7.2 哪些需根据实际需求调整

| 项 | 为何需调整 | 调整建议 |
|----|------------|----------|
| 权限点/角色/菜单 | 业务角色与权限模型因项目而异 | 按实际角色设计菜单（type=1）、API（type=3）与数据权限（type=2），不要照搬示例编码 |
| 配置项/开关/环境地址 | 开发、测试、生产地址与凭据不同 | 通过 `@ConfigurationProperties` 与 Nacos/环境变量覆盖；生产禁用默认密码与示例凭据 |
| 实体/表结构/索引 | 业务字段与查询路径不同 | 按真实查询推导索引；金额/状态/租户字段与逻辑删除策略按实际建模；上线走迁移脚本 |
| 缓存策略 | 数据一致性要求、热点与容量不同 | 调整 TTL/多级开关/失效策略，评估本地 L1 与广播失效成本 |
| MQ 主题/上下文/记录器 | 业务消息可靠性与隔离要求不同 | 按 `mq-api` 契约配置上下文、消费身份与记录器；评估清理与重试策略 |
| 模块拆分与部署拓扑 | 部署规模、团队边界与性能要求不同 | 单体 `app` 够用不拆服务；确有独立扩缩容/隔离需求再拆 Dubbo 服务或 Go 提供者 |
| 前端表单/页面 | 业务交互与字段布局不同 | 通过配置键、props、插槽与自定义组件扩展，不复制通用组件源码 |
| 第三方接入方式 | 宿主语言/运行时、网络与安全要求不同 | 在 SDK、直连 REST、Go 提供者之间按[第 6 章](#6-第三方开发者接入路径)条件选择，不强行统一 |

### 7.3 哪些不应照搬

1. **其他开源项目的技术事实**：其 JDK/框架版本、中间件选型（如 RocketMQ、Seata）、MySQL 表名、端口、命令、示例 IP/凭据、权限表设计均属于另一套项目，**不能**写入本项目的 README、quick-start 或架构说明；可借鉴其“目标—路径—验收、章导览、检查题、风险标注”等写法，但不能迁移事实。
2. **照搬他项目默认能力/写法**：不加判断照抄 `AbstractCrudController` 到不适配的复杂流程、把接口直接写进 Controller 逻辑、用数据库唯一约束代替业务判重、在业务代码自行 `new ObjectMapper()`/直接引入中间件客户端，均违背本项目规范。
3. **把示例配置当生产配置**：`etc/docker/docker-compose.yml` 中的端口、账号、密码仅用于本地开发；生产凭据、CORS、文档开关、自动建表开关须按 [06 规范](guideline/06-部署与运维规范.md) 与 [04 规范](guideline/04-接口设计与上线规范.md) 调整。
4. **过度下沉/过度拆分**：为了“看起来架构化”新增中间层、拆分无独立运行边界的模块、为所有页面复制独立表格/表单组件，都会增加维护成本并违反“最小实现/默认能力优先”。

### 7.4 写作原则说明

本文与 [quick-start](quick-start/README.md) 采用教程型文档写法：入口给出目标—路径—验收、单篇结论先行与小粒度表格、提供“读完能做到”和范围边界、排障按现象驱动。结合本项目实际做了裁剪：

- 不将检查题模板套用到所有文档，仅在教程/排障/二开页按需使用；
- 规范细节不重复粘贴，改为链接 [docs/guideline/](guideline/01-项目总览.md) 与专题文档，保持单一事实来源；
- 所有路径、版本、命令、配置以当前仓库源码/POM/配置为准，并在文档中保留“以源码为准”的事实基线说明。

## 8. 常见误区与自检清单

### 8.1 常见误区

| 误区 | 正确做法 |
|------|----------|
| 直接复制外部开源项目文档中的提示或命令到本项目文档/代码 | 回到本项目源码、POM、配置核对；只借写法不借事实 |
| 标准 CRUD 手写四个接口流程 | 优先继承 `AbstractCrudController` + 服务模板 + 默认前端能力 |
| 把业务判空/存在性校验写在 Controller 或依赖数据库约束 | 全部业务校验在 Service 用 `AssertUtil`；数据库只存数据与查询加速 |
| 新 i18n key 只加中文或直接硬编码提示 | 同时维护 `messages-{module}.properties` 与英文资源，前端用 `$t()` |
| 随意加唯一索引/外键/触发器 | 业务层判重/加锁；索引来自查询并声明在 `@Table`，禁止唯一索引 |
| 修改公共契约方法签名 | 新增方法承载新逻辑，旧方法标 `@Deprecated` |
| 业务代码自建 ObjectMapper、直接引入中间件客户端 | 统一走 `JsonUtils`/`ITransformer` 与 `*-api` 契约 |
| 依赖 AI 执行编译/构建/测试验证 | AI 仅做静态校验并给出结论；编译/启动/实机验证由开发者完成 |
| 把生产环境交给自动建表与默认密码 | 生产关闭 `jkit.sql.auto`、走增量 SQL 与 Nacos/密钥管理，关闭或保护文档端点 |

### 8.2 二开交付前自检（摘要）

| 级别 | 检查项 |
|------|--------|
| [必须] | 改动范围与需求一致；按场景选择了默认能力优先路径，未重复造轮子 |
| [必须] | Controller/Service/Mapper/Entity 分层正确；地址分区 `/public` 或 `/private` 正确；响应统一 `AjaxResult` |
| [必须] | 所有业务校验走 `AssertUtil...i18n().throwIt()`；i18n 中英文 key 同步；无硬编码用户文案 |
| [必须] | 配置走 Property 类 + `tbs.{module}.enable`，无散落 `@Value`；无密钥/密码入 Git |
| [必须] | 实体/索引符合规则（索引来自查询、只写 `@Table`、无唯一索引/DB 业务约束） |
| [必须] | 公共契约变更向后兼容；错误码新增已三处同步；权限点已登记 |
| [必须] | 已按 [07 检查清单](guideline/07-Code-Review检查清单.md) 完成静态自检，核心路径与错误分支由开发者实机验证 |
| [建议] | 模块行为变化已同步模块 README/相关文档；新增约定先更新[总纲](../DEVELOPMENT_GUIDELINE.md)/[分册](guideline/01-项目总览.md)并记录变更 |
| [禁止] | 照搬仓库外项目事实、引入未要求的抽象/依赖、伪造已验证结论 |

> 完整检查项、评审输出格式与各技术域检查细则以 [07-Code-Review检查清单.md](guideline/07-Code-Review检查清单.md) 为准。

## 9. 参考文档索引

| 文档 | 内容 |
|------|------|
| [README.md](../README.md) | 项目总入口与模块/技术栈/快速开始导航 |
| [DEVELOPMENT_GUIDELINE.md](../DEVELOPMENT_GUIDELINE.md) | 开发总纲与全局铁律原文、AI 协作边界、维护约定 |
| **快速上手（quick-start）** | |
| [quick-start/README.md](quick-start/README.md) | 按目标/时间/角色/内部特色能力组织的阅读路径与验收结果 |
| [01-environment.md](quick-start/01-environment.md) | 环境要求、Docker 依赖服务、数据库初始化与配置来源 |
| [02-backend-start.md](quick-start/02-backend-start.md) | 主应用启动、常用配置、可选服务与启动验收 |
| [03-frontend-start.md](quick-start/03-frontend-start.md) | 管理后台启动、`/api` 代理、构建与 Nginx 入口 |
| [04-first-api-call.md](quick-start/04-first-api-call.md) | 统一响应、登录令牌、私有接口调用与错误码语义 |
| [05-first-business-feature.md](quick-start/05-first-business-feature.md) | 标准后台 CRUD 二开步骤、表单配置生成与验收清单 |
| [06-third-party-integration.md](quick-start/06-third-party-integration.md) | Java/C# SDK、REST、Go 轻量提供者接入与选型 |
| [07-troubleshooting.md](quick-start/07-troubleshooting.md) | 启动、登录、接口、中间件常见现象排查 |
| [08-generic-api-http.md](quick-start/08-generic-api-http.md) | 微服务转 HTTP 接口（泛化 API）：配置、调用、Demo、排错与迁移 |
| [09-provider-routing-and-data-handler.md](quick-start/09-provider-routing-and-data-handler.md) | 多来源路由、跨来源实例盘点、ITableDataHandler 数据处理器与 CSV 导入 |
| **规范分册（docs/guideline/）** | |
| [01-项目总览](guideline/01-项目总览.md) | 项目定位、模块地图、运行拓扑、配置分层（技术栈版本以 POM 为准） |
| [02-中间件模块开发规范](guideline/02-中间件模块开发规范.md) | api/impl 拆分、包结构、自动装配、配置 Property、模块 i18n、JSON/工具封装 |
| [03-功能模块开发规范](guideline/03-功能模块开发规范.md) | 实体、QueryEngine/GenericMapper、Service、断言/i18n、缓存 |
| [04-接口设计与上线规范](guideline/04-接口设计与上线规范.md) | URL 分区、Controller/OpenAPI、统一响应与错误码、权限、前后端对接与上线 |
| [05-前端开发规范](guideline/05-前端开发规范.md) | 前端目录、代码风格、request 封装、i18n、路由、组件与响应式 |
| [06-部署与运维规范](guideline/06-部署与运维规范.md) | Compose、Nacos、Jenkins、Nginx、发布检查单 |
| [07-Code-Review检查清单](guideline/07-Code-Review检查清单.md) | 按级别划分的评审清单与输出格式 |
| **专题指南与设计文档（docs/）** | |
| [crud-default-capabilities.md](crud-default-capabilities.md) | AbstractCrudController、Service 模板、前端默认能力（含表单配置生成）的用法与规范 |
| [detail-page-architecture.md](detail-page-architecture.md) | 基于 URL 参数的详情页跳转架构与通用 mixin |
| [generic-api-architecture-rethink.md](generic-api-architecture-rethink.md) | 泛化调用架构方案（微服务方法配置化转 HTTP 接口） |
| [go-dubbo-provider-guide.md](go-dubbo-provider-guide.md) | Go 轻量提供者实现、契约、类型口径与验收 |
| [i18n-implementation-guide.md](i18n-implementation-guide.md) | 国际化实现、数据库动态消息与消息管理 |
| [login-pluggable-architecture.md](login-pluggable-architecture.md) | 可插拔登录与统一登录授权架构 |
| [mq-v2-design-outline.md](mq-v2-design-outline.md) | MQ v2 记录驱动模型与契约 |
| [object-provider-usage-guide.md](object-provider-usage-guide.md) | 多来源路由、`@RoutingRef`、`IRouteMeta` 与全量实例枚举用法 |
| [push-usage-guide.md](push-usage-guide.md) | 推送消息中心与 SSE 接入、端点与帧格式 |
| [registry-center-implementation-guide.md](registry-center-implementation-guide.md) | 注册中心贡献者链、坐标模型、探针与扩展实现 |
| [script-engine-event-orchestration.md](script-engine-event-orchestration.md) | 脚本引擎事件—订阅—触发—执行编排 |
| [typed-payload-serialization-guide.md](typed-payload-serialization-guide.md) | 类型化载荷信封与内部序列化边界 |
| [推送消息中心设计方案.md](推送消息中心设计方案.md) | 推送/消息中心设计决策、信令与拉取分离方案 |
| [版本管理现状梳理.md](版本管理现状梳理.md) | 视图路由/版本管理现状与待核对项梳理 |
| **版本与发布** | |
| [v1.8-release-notes.md](release/v1.8-release-notes.md) | 版本变更、兼容性与升级注意 |

---

**维护人**: abstergo　**最后更新**: 2026-12-26
