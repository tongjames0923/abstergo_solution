# Abstergo Solution

> 基于 **Java 21 + Spring Boot 3.3.5 + Dubbo 3.3.4 + Nacos** 的企业级微服务快速开发平台：以「契约/实现分离、注解驱动装配、模块化 i18n、统一响应」为核心设计，内置认证授权、系统管理、动态视图路由与表单、缓存、消息队列、任务调度、对象存储、推送、事件编排、操作日志等能力；配套 Vue 2 + Element UI 管理后台、Java/C# 客户端 SDK 与独立 Go 轻量 Dubbo 提供者。
>
> 本 README 是**项目总入口**：首次上手请走 [快速上手（quick-start）](docs/quick-start/README.md)；二次开发规范、架构关键路径与第三方接入选型见 [项目架构与开发规范说明](docs/architecture-and-development-guide.md)；开发约束原文见 [DEVELOPMENT_GUIDELINE.md](DEVELOPMENT_GUIDELINE.md)。

## 快速导航

| 我想…… | 推荐入口 |
|--------|----------|
| 30 分钟跑起本地链路并登录 | [quick-start：环境与依赖](docs/quick-start/01-environment.md) → [后端启动](docs/quick-start/02-backend-start.md) → [前端启动](docs/quick-start/03-frontend-start.md) |
| 读懂架构、模块边界与请求链路 | [项目架构与开发规范说明](docs/architecture-and-development-guide.md) |
| 调用第一个 API / 联调登录 | [quick-start：首个 API 调用](docs/quick-start/04-first-api-call.md) |
| 完成第一个后台管理二开功能 | [quick-start：首个业务功能](docs/quick-start/05-first-business-feature.md) + [CRUD 控制器与前端默认能力指南](docs/crud-default-capabilities.md) |
| 第三方应用/SDK/Go RPC 接入 | [quick-start：第三方接入](docs/quick-start/06-third-party-integration.md) + [架构与开发规范说明 第 6 章](docs/architecture-and-development-guide.md#6-第三方开发者接入路径) |
| 把已有微服务方法配置成 HTTP 接口 | [quick-start：微服务转 HTTP 接口](docs/quick-start/08-generic-api-http.md) + [架构说明 1.6 节](docs/architecture-and-development-guide.md) |
| 同一接口多来源调用、跨来源盘点与数据处理器 | [quick-start：多来源路由与数据处理器](docs/quick-start/09-provider-routing-and-data-handler.md) + [多来源路由使用指南](docs/object-provider-usage-guide.md) |
| 查编码规范、接口协议与 CR 清单 | [docs/guideline/ 规范分册](#文档导航) + [07-Code-Review检查清单](docs/guideline/07-Code-Review检查清单.md) |
| 遇到启动/登录/联调问题 | [quick-start：常见问题排查](docs/quick-start/07-troubleshooting.md) |

## 项目定位与读者

Abstergo Solution 面向需要快速落地企业级后台与微服务能力的团队，提供“可直接运行的主应用 + 可按需引入的技术/业务模块 + 可对接多语言客户端”。适合三类读者：

| 读者 | 关注重点 | 建议入口 |
|------|----------|----------|
| 二次开发开发者 | 模块边界、目录与包约定、默认 CRUD/表单/表格能力、接口/权限/i18n/索引规范 | [架构与开发规范说明](docs/architecture-and-development-guide.md) |
| 第三方开发者/客户端团队 | REST API 认证与令牌、Java/C# SDK、SSE 推送、应用升级、Go 轻量提供者 | [架构与开发规范说明 第 6 章](docs/architecture-and-development-guide.md#6-第三方开发者接入路径) + [quick-start 第三方接入](docs/quick-start/06-third-party-integration.md) |
| 架构/运维/维护者 | 技术栈、模块依赖方向、配置与发布、版本兼容与上线检查 | 本 README [架构总览](#架构总览) / [配置与部署要点](#配置与部署要点) + [06 部署与运维规范](docs/guideline/06-部署与运维规范.md) |

## 核心特性

- **微服务方法配置化转 HTTP 接口（泛化 API）**：在 `sys_generic_api` / `sys_generic_api_param` 登记接口、方法、`business`（Dubbo group）、鉴权与入参定义后，即可通过 `POST /public 或 /private/genric/call/{apiId}` 调用任意标准 Dubbo 微服务方法；网关不持接口 jar、服务方不改代码，支持命名式/位置式 JSON、`/meta` 参数自描述与 `/private` 登录/预认证链。
- **多来源路由、全量实例盘点与数据处理器**：同一接口可同时由本地 Spring Bean 与远端 Dubbo 提供者实现，`@RoutingRef` + `IRouteMeta` 按 `business`/`version` 统一寻址（本地优先、远端兜底），`IRegistryCenter` 逐来源全量枚举实例并提供 `/public/provider/contributors` 探针；`ITableDataHandler` + `TableDataHandlerRegistry` 跨本地/远端盘点数据处理器，支持 CSV 上传解析、ID 校验与示例模板下载（内置用户导入、JSON 日志、远程统计处理器）。
- **注解驱动装配与契约隔离**：模块通过 `@EnableTbs*` / `@Use*` 或 Spring Boot 自动装配按需启用；技术型模块按 `api`（契约，零实现依赖）与 `impl`（实现）拆分，业务只依赖契约，切换实现不影响业务代码。
- **统一响应、断言分级与国际化**：HTTP 接口统一返回 `AjaxResult{code,message,data}` 与全局错误码语义；业务校验使用 `AssertUtil...i18n(key)...throwIt()` 分级异常；后端模块化 `messages-{module}.properties` 中英双语、前端 `$t()` + `Accept-Language` 联动。
- **默认能力优先的后台开发**：标准 CRUD 基于 `AbstractCrudController` + `service-template`（事务、审计、逻辑删除、分页、缓存失效）；前端提供 `QuickUseManagementView`、`DynamicForm`、`DynamicTable` 等配置驱动组件与动态路由/表单配置。
- **自研 SQL 与数据访问规范**：`QueryEngine` 注解驱动 SQL 构建 + `GenericMapper` 通用 CRUD + 多方言/多数据源路由；索引必须由查询驱动并声明在实体 `@Table(indexes=...)`，数据库不承担业务规则兜底。
- **缓存、MQ 与事件能力**：Redisson + Caffeine 多级缓存、跨节点失效广播；MQ v2 厂商无关契约（记录驱动消费/单飞/消费与发送记录）；脚本引擎与事件编排闭环（上报 → 订阅/条件 → 动作）；SSE/WebSocket 推送协议与消息中心。
- **可扩展运行形态**：`app` 主应用聚合装配（默认 `:8083`）；数据字典、日志、CDC 可按需独立服务部署；Go 轻量提供者以单二进制注册同一 Nacos（`dubbo://` TCP + hessian2），由 Java 侧泛化链路消费。
- **多语言客户端接入**：Java SDK（纯 OkHttp，无 Spring 依赖）与 C# SDK（`netstandard2.0`）能力对齐，封装统一登录（密码/企微/第三方）、推送消息中心、SSE 订阅、应用升级检查与安装包下载。
- **可观测与蓝绿验证**：SQL 观测与慢 SQL 配置、操作日志；`/public/gateway/version` 版本探针返回构建版本、版本码与视图路由版本，支撑蓝绿发布验证。

### 内部特色能力（先了解这些默认资产）

除通用框架能力外，本项目内建了一组可直接复用于二开与第三方接入的自研/特色能力，完整说明见 [架构与开发规范说明 1.5 节](docs/architecture-and-development-guide.md#15-项目内部特色能力速览)：

| 特色能力 | 关键价值 | 入口 |
|----------|----------|------|
| **多来源路由 + 跨来源实例全量枚举** | 同一接口本地 Spring Bean 与 Dubbo 远端实例统一发现与寻址：`IRouteMeta`（接口）自述 `business`/`version` 坐标、`@RoutingRef` 注入代理（本地优先、远端兜底）；`IRegistryCenter` 逐 `spring`/`dubbo` 来源全量枚举，`/public/provider/contributors` 探针盘点全部实例 | [多来源路由指南](docs/object-provider-usage-guide.md)、[注册中心实现指南](docs/registry-center-implementation-guide.md)、[quick-start 09](docs/quick-start/09-provider-routing-and-data-handler.md) |
| **微服务数据处理器（ITableDataHandler）** | 跨本地/远端全量盘点数据处理器并按 `handlerId` 选用（坐标寻址 + `getId()` 兜底）；支持 CSV 上传解析、ID 校验、示例模板下载；内置用户导入、JSON 日志与远程统计处理器（`@DubboService` 导出） | [quick-start 09](docs/quick-start/09-provider-routing-and-data-handler.md)、[app/README.md](app/README.md) |
| **微服务转 HTTP 接口（泛化 API）★** | **只做配置即可把任意标准 Dubbo 服务方法暴露成 HTTP 接口**：不写 Controller、网关不持接口 jar、服务方不改代码；命名式/位置式入参、`/meta` 参数自描述、`/public` 与 `/private` 分区、登录/预认证链；Java 与 Go 轻量提供者均适用 | [quick-start：微服务转 HTTP](docs/quick-start/08-generic-api-http.md)、[泛化 API 架构指南](docs/generic-api-architecture-rethink.md) |
| 注解驱动装配 + api/impl 契约隔离 | 模块按需启用、重复导入去重；切换实现不改业务代码 | [02 中间件模块规范](docs/guideline/02-中间件模块开发规范.md) |
| 默认 CRUD + 服务模板 + 表单配置自动生成 | 标准后台功能开箱即用；`FormCreator` 可从 Controller 生成表单配置草稿，`FormEditor` 可视化确认微调 | [CRUD 默认能力指南](docs/crud-default-capabilities.md) |
| QueryEngine + 索引/数据库边界规则 | 注解 Q → DSL → 多方言 SQL；索引由查询驱动只写 `@Table`，禁止唯一索引/数据库业务约束兜底 | [sql/README.md](sql/README.md)、[03 功能模块规范](docs/guideline/03-功能模块开发规范.md) |
| 断言分级 + 模块化 i18n + 数据库动态消息 | 统一错误分级与中英资源；数据库消息快照 + 提交后重载，支持后台维护文案 | [i18n 实现说明](docs/i18n-implementation-guide.md) |
| 类型化载荷序列化信封 | 内部 Redis/MQ/CacheUtils 多态与泛型类型保真，HTTP 契约保持普通 JSON | [类型化载荷序列化说明](docs/typed-payload-serialization-guide.md) |
| 动态视图路由版本管理 + 蓝绿探针 + 事件编排 | 路由版本回滚与兼容判定；`/public/gateway/version` 版本探针；事件上报→订阅/条件→动作编排 | [dynamic-view-route/README.md](dynamic-view-route/README.md)、[事件编排说明](docs/script-engine-event-orchestration.md) |
| MQ v2 记录驱动 + 推送消息中心 | 厂商无关 MQ 契约与主记录/消费台账/发送记录/单飞；SSE/WS 只推信令、正文拉取，支持历史/未读/回执 | [MQ v2 设计概要](docs/mq-v2-design-outline.md)、[推送接入指南](docs/push-usage-guide.md) |
| 多语言 SDK + Go 轻量提供者 + 运维观测 | Java/C# SDK 对齐登录/推送/SSE/升级；Go 单二进制注册同一 Nacos 经泛化调用消费；SQL 观测、XXL-Job 后台任务与可选 CDC | [sdk/README.md](sdk/README.md)、[Go 指南](docs/go-dubbo-provider-guide.md)、[xxl-job-mod/README.md](xxl-job-mod/README.md) |

## 架构总览

```mermaid
flowchart LR
    subgraph CLIENT["访问方"]
        UI["app-ui-vue<br/>Vue 2 + Element UI :9528"]
        SDK["Java SDK / C# SDK"]
        TP["第三方 HTTP 调用方"]
    end
    subgraph ACCESS["接入"]
        NG["Nginx（生产参考 nginx.conf）<br/>静态资源 + /api 反代"]
    end
    subgraph SVC["后端服务（Dubbo + Nacos）"]
        APP["app 主应用 :8083<br/>认证/系统管理/缓存/OSS/推送/事件编排/泛化调用"]
        DIC["dic-service<br/>数据字典"]
        LOG["logging<br/>日志服务"]
        CDC["cdc-service（可选）"]
        GO["Go 轻量提供者 :20001<br/>dubbo TCP + hessian2"]
    end
    subgraph INFRA["本地依赖（etc/docker/docker-compose.yml）"]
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

更完整的请求链路、权限与 i18n 链路、MQ/事件/推送链路说明见 [项目架构与开发规范说明 第 1 章](docs/architecture-and-development-guide.md#1-整体架构与关键路径)。

### 模块地图

根 `pom.xml` 当前聚合 **26 个 Maven 模块**（含 `updater-gui`；其文档并入 [updater](updater/README.md)）；另有 4 个非 POM 工程：前端 [app-ui-vue](app-ui-vue/README.md)、C# SDK [sdk-csharp](sdk-csharp/README.md)、独立 Go module [dubbo-go-starter](dubbo-go-starter/README.md) 与 [dubbo-db-demo](dubbo-db-demo/README.md)。

| 分层 | 模块 | 职责摘要 |
|------|------|----------|
| 基础层 | [common](common/README.md)、[async](async/README.md)、[sql](sql/README.md)、[web](web/README.md)、[service-template](service-template/README.md) | 断言/i18n/分页/JSON/DataHolder 等通用底座；线程池/事件广播/调度；QueryEngine 与 GenericMapper；Web 安全/统一响应/上下文/泛化；服务模板与实体/树服务契约 |
| 契约与实现层 | [shared](shared/README.md)、[cache](cache/README.md)、[tree-struct](tree-struct/README.md)、[dynamic-view-route](dynamic-view-route/README.md)、[script-engine](script-engine/README.md)、[system](system/README.md)、[mq-mod](mq-mod/README.md)、[rabbitmq-mod](rabbitmq-mod/README.md)、[redis-mod](redis-mod/README.md)、[push-mod](push-mod/README.md)、[oss](oss/README.md)、[cdc-mod](cdc-mod/README.md)、[xxl-job-mod](xxl-job-mod/README.md)、[open-api-starter](open-api-starter/README.md)、[updater](updater/README.md) | 共享实体/条件/Mapper；缓存与失效；闭包表树；动态路由与表单配置；脚本与事件编排；系统管理默认实现（含 `AbstractCrudController`）；MQ v2 契约与 RabbitMQ/Redisson 实现；推送协议与 SSE/WS；对象存储；CDC；调度执行器；Knife4j 文档；自动更新 |
| 应用与运行服务 | [app](app/README.md)、[dic](dic/README.md)、[logging](logging/README.md)、[cdc-service](cdc-service/README.md)、[app-ui-vue](app-ui-vue/README.md) | 主应用运行包（`:8083`，40 个控制器）；数据字典独立服务；日志服务；可选 CDC 发出服务；Vue 2 管理后台 |
| 客户端与轻量提供者 | [sdk](sdk/README.md)、[sdk-csharp](sdk-csharp/README.md)、[dubbo-go-starter](dubbo-go-starter/README.md)、[dubbo-db-demo](dubbo-db-demo/README.md) | Java SDK；C# SDK；Go 轻量提供者可复用库与示例服务（`:20001`） |

启用注解与依赖方向说明见各模块 README 与 [02-中间件模块开发规范](docs/guideline/02-中间件模块开发规范.md)；`sql` 由 Spring Boot `AutoConfiguration.imports` 自动装配，无需 `@EnableTbsSql`。

## 快速开始

> 完整步骤（含 Windows 下 SQL 导入方式、配置说明与验收清单）见 [docs/quick-start/](docs/quick-start/README.md)；以下为最小命令摘要。

**环境**：JDK 21、Maven 3.6.3+、Docker + Compose、Node.js/npm（`package.json` 声明 `node >=8.9`，构建基线 Node 16，详见 [环境要求](docs/quick-start/01-environment.md)）。

```bash
# 1. 启动本地依赖服务（MySQL/Nacos/Redis/RabbitMQ/MinIO/XXL-Job/Dubbo Admin）
cd etc/docker
docker compose up -d
cd ../..

# 2. 创建三个库（core_app / nacos_config / xxl_job）并导入 Nacos、XXL-Job 初始化脚本
mysql -h127.0.0.1 -uroot -p123456 -e "CREATE DATABASE IF NOT EXISTS core_app DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE DATABASE IF NOT EXISTS nacos_config DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE DATABASE IF NOT EXISTS xxl_job DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
mysql -h127.0.0.1 -uroot -p123456 nacos_config < etc/sql_file/nacos_config.sql
mysql -h127.0.0.1 -uroot -p123456 xxl_job < etc/sql_file/xxl-job/xxl_job_init.sql

# 3. 构建并启动主应用（默认 :8083）
mvn clean package -pl app -am
java -jar app/target/app-1.0-SNAPSHOT.jar

# 4. 另开终端启动前端（默认 :9528）
cd app-ui-vue
npm install
npm run dev
```

- 管理后台：`http://localhost:9528`（本地示例管理员 `admin / 123456`，以初始化数据为准；本地开发不依赖 Mock）。
- Knife4j 文档：`http://127.0.0.1:8083/doc.html`；版本探针：`GET http://127.0.0.1:8083/public/gateway/version`。
- 常用启动命令与配置说明见 [app/README.md](app/README.md)、[app-ui-vue/README.md](app-ui-vue/README.md)；启动/登录/联调问题见 [常见问题排查](docs/quick-start/07-troubleshooting.md)。

> 注意：`etc/docker/docker-compose.yml` 与示例中的账号/地址只用于本地开发；生产请使用独立凭据、关闭自动建表（`JKIT_SQL_AUTO_ENABLED=false`）与文档端点（`tbs.knife4j.enable=false`），并走增量迁移脚本。

## 二次开发与第三方接入路径

| 场景 | 推荐实现路径 | 关键边界/注意 |
|------|--------------|---------------|
| 同一接口多来源实现/跨来源全量盘点 | 本地实现 `IRouteMeta.getMeta()` 声明坐标，远端用 `@DubboService(group/version)`；字段用 `@RoutingRef` 注入统一代理；全量枚举注入 `IRegistryCenter`（贡献者探针 `/public/provider/contributors` 可验证） | 本地未声明坐标且指定 `business` 时不命中；默认 `noProvider` 只告警返回 `null`，用 `ErrorThrowNoProviderHandler` 可立即暴露；无实时上下线事件、秒级延迟；不保障事务/离线送达 |
| 跨服务数据处理器 / CSV 导入 | 实现 `ITableDataHandler`（本地 `@Component` 或远端 `@Bean @DubboService`），CSV 走 `/private/data/handle/csv/{handlerId}`；选项/校验/模板走 `/private/data/handler/**`；前端用 `DataHandleUpload` | 用于表格数据导入处理而非通用分页查询；当前 `TableData` 内存解析，超大文件需分批；`handle` 返回 `void`；`handlerId` 保持稳定；远端发现依赖同一 Nacos 与 provider 开关 |
| 已有 Dubbo 微服务方法转 HTTP 接口 | 配置泛化 API：登记 `sys_generic_api` + `sys_generic_api_param`（接口/方法/`business`/`need_auth`/入参定义），调用 `/public 或 /private/genric/call/{apiId}`；`/meta/{apiId}` 提供参数自描述 | 仅单方法直出；需要多接口编排/聚合/复杂校验仍写 Controller+Service；`business` 必须匹配提供者 group（空只匹配无 group，`*` 不限）；`need_auth=true` 只能走 `/private`；新接入不要用旧 `/invoke` 信封入口 |
| 标准后台 CRUD | 后端继承 `AbstractCrudController` + `IServiceTemplate`/`AbstractLogicDeleteFullFeatureServiceTemplate`；前端复用 `QuickUseManagementView` + `DynamicForm` + `DynamicTable` | 不要手写四件套流程；扩展优先覆写并调用 `super.*` |
| 非标准业务接口/聚合查询 | `BaseController` 领域端点 + Service 业务编排 + Form/VO + `AssertUtil`/i18n + OpenAPI 注解 + `@PreAuthorize` | Controller 不写业务校验、不直接调 Mapper |
| 数据表/实体/索引变更 | Entity + `Q` 条件 + `QueryEngine`/`GenericMapper`；索引来自查询并写在 `@Table(indexes=...)`；上线走 `etc/sql_file/` 增量脚本 | 禁止唯一索引/外键/触发器等 DB 兜底；生产关闭开发式自动建表 |
| 前端新增页面 | `src/views/` 页面 + `src/api/{biz}.js`（统一 `request.js`）+ 动态菜单/路由 + `$t()` 文案 | 禁止绕过 `request.js` 自建请求；不混用 Vue 3 语法 |
| 新业务/技术能力 | 业务优先在现有 `system`/业务模块扩展；技术能力按 `api`/`impl` 与自动装配/启用注解组织，提供 `tbs.{module}.enable` 开关 | 只有独立部署/隔离需要才拆新运行服务 |
| 第三方客户端接入 | Java 用 [sdk](sdk/README.md)、.NET 用 [sdk-csharp](sdk-csharp/README.md)、其他语言走 REST API；少量简单 RPC 用 [Go 轻量提供者](docs/go-dubbo-provider-guide.md) | SDK 不实现刷新令牌（405/468 需重新登录）；Go 提供者不承载核心业务/无 Spring 生态能力 |

完整的场景决策表、取舍对比与交付动线见架构与开发规范说明 [第 4 章](docs/architecture-and-development-guide.md#4-协作与交付流程)、[第 5 章](docs/architecture-and-development-guide.md#5-二次开发实现路径与选型建议)、[第 6 章](docs/architecture-and-development-guide.md#6-第三方开发者接入路径)；快速上手见 [首个业务功能](docs/quick-start/05-first-business-feature.md) 与 [第三方接入](docs/quick-start/06-third-party-integration.md)。

## 技术栈

> 版本以当前根 `pom.xml`、`app-ui-vue/package.json` 与各 Go module/工程配置为准；环境完整要求见 [quick-start/01-environment.md](docs/quick-start/01-environment.md)。

| 分类 | 技术 | 版本 |
|------|------|------|
| 语言/运行时 | Java | 21 |
| 核心框架 | Spring Boot / Spring Cloud / Spring Cloud Alibaba | 3.3.5 / 2023.0.3 / 2023.0.1.2 |
| 微服务 RPC | Dubbo | 3.3.4 |
| 注册/配置中心 | Nacos | v2.5.3（本地 Compose） |
| 数据库/ORM | MySQL 8.4 + Connector/J 9.7.0；MyBatis Spring Boot 3.0.5；jkit-sql-auto 2.0.4 | 见左 |
| 自研 SQL/路由 | `sql` 模块（QueryEngine / GenericMapper / 方言与多数据源路由） | 随仓库快照 |
| 缓存 | Redisson + Caffeine 多级缓存 | 3.52.0 |
| 消息队列 | RabbitMQ（本地 Compose 4.3；MQ v2 契约 + RabbitMQ 适配） | 4.3 |
| 任务调度 | XXL-Job | 2.5.0 |
| 对象存储 | MinIO Java SDK | 8.5.7 |
| CDC（可选） | Debezium Embedded（SQL Server 捕获） | 3.0.8.Final |
| API 文档 | Knife4j（OpenAPI 3） | 4.5.0 |
| 工具库 | Hutool / Lombok | 5.8.22 / 1.18.34 |
| 管理前端 | Vue / Element UI / Vuex / Vue Router / vue-i18n / Axios / Vue CLI | 2.6.10 / 2.15.14 / 3.1.0 / 3.0.6 / ^8.28.2 / 0.18.1 / 4.4.4 |
| Java 客户端 SDK | OkHttp + okhttp-sse + Jackson + SLF4J（无 Spring 依赖） | OkHttp 4.12.0 |
| C# 客户端 SDK | `netstandard2.0`（.NET Framework 4.6.2+ / .NET 6/8） | 随仓库 |
| Go 轻量提供者 | Go 1.27 + dubbo-go v3.3.2 + hessian2 1.12.5（独立 Go module） | 见 [Go 指南](docs/go-dubbo-provider-guide.md) |

## 文档导航

| 文档 | 内容 |
|------|------|
| [docs/quick-start/](docs/quick-start/README.md) | 环境与数据库、后端/前端启动、首个 API 调用、首个业务功能二开、第三方接入、常见问题排查、[08 微服务转 HTTP](docs/quick-start/08-generic-api-http.md)、[09 多来源路由与数据处理器](docs/quick-start/09-provider-routing-and-data-handler.md) |
| [docs/architecture-and-development-guide.md](docs/architecture-and-development-guide.md) | 面向二开与第三方开发者的架构关键路径、目录/编码规范、协作流程、二开选型、第三方接入与复用/调整/借鉴边界 |
| [DEVELOPMENT_GUIDELINE.md](DEVELOPMENT_GUIDELINE.md) | 开发总纲、18 条全局铁律、AI 辅助开发边界、维护约定 |
| [01-项目总览](docs/guideline/01-项目总览.md) | 项目定位、模块地图、运行拓扑与配置分层 |
| [02-中间件模块开发规范](docs/guideline/02-中间件模块开发规范.md) | api/impl 拆分、包结构、自动装配、配置 Property、模块化 i18n、JSON/工具封装 |
| [03-功能模块开发规范](docs/guideline/03-功能模块开发规范.md) | 实体、QueryEngine/GenericMapper、Service、断言/i18n、缓存与数据访问规范 |
| [04-接口设计与上线规范](docs/guideline/04-接口设计与上线规范.md) | URL 分区、Controller/OpenAPI、统一响应与错误码、权限、前后端对接与上线流程 |
| [05-前端开发规范](docs/guideline/05-前端开发规范.md) | Vue 2 工程结构、代码风格、API 封装、国际化、路由权限、响应式适配 |
| [06-部署与运维规范](docs/guideline/06-部署与运维规范.md) | Docker Compose、Nacos、Jenkins、Nginx 与发布检查单 |
| [07-Code-Review检查清单](docs/guideline/07-Code-Review检查清单.md) | 三级检查清单（必须/禁止/建议）与评审输出格式 |
| 专题指南 | [CRUD 默认能力](docs/crud-default-capabilities.md)、[类型化载荷序列化](docs/typed-payload-serialization-guide.md)、[MQ v2 设计概要](docs/mq-v2-design-outline.md)、[推送接入指南](docs/push-usage-guide.md)、[事件编排](docs/script-engine-event-orchestration.md)、[Go 轻量提供者](docs/go-dubbo-provider-guide.md)、[i18n 实现](docs/i18n-implementation-guide.md)、[泛化 API](docs/generic-api-architecture-rethink.md)、[可插拔登录](docs/login-pluggable-architecture.md)、[详情页架构](docs/detail-page-architecture.md)、[多来源路由](docs/object-provider-usage-guide.md)、[注册中心实现](docs/registry-center-implementation-guide.md) |
| 版本与现状 | [v1.8 版本变更与兼容性说明](docs/release/v1.8-release-notes.md)、[版本管理现状梳理](docs/版本管理现状梳理.md)、[推送消息中心设计方案](docs/推送消息中心设计方案.md) |

## 配置与部署要点

- **配置分层**：`application.yml` 通过 `spring.config.import` 从 Nacos 导入 `RABBITMQ.yml`、`CoreAppDb.yml`、`REDIS.yml`、`app-service.yml`（均带 `optional:`，Nacos 不可用时回退本地 profile）；本地 profile 为 `application-{tbs,db,redis,mq,log}.yml`；常用环境变量与默认值见 [quick-start/01](docs/quick-start/01-environment.md)、[quick-start/02](docs/quick-start/02-backend-start.md) 与 [app/README.md](app/README.md)。
- **本地默认值**：MySQL `root/123456`、数据库 `core_app`；`DB_PASSWORD` 源码默认 `123456`；Redis 密码 `123456`；RabbitMQ `admin/admin123`；MinIO `minioadmin/minioadmin`；XXL-Job accessToken `123456789`。仅限本地/示例，生产必须替换。
- **生产建议**：`JKIT_SQL_AUTO_ENABLED=false` 并使用 `etc/sql_file/` 迁移脚本；关闭 `tbs.knife4j.enable`；新错误码/权限/菜单按 [04 规范](docs/guideline/04-接口设计与上线规范.md) 登记；变更公共契约遵循向后兼容策略。
- **构建与部署**：后端 Jenkins 构建 `mvn clean package` 并部署 `app/target/*.jar`；前端在 `app-ui-vue` 执行 `npm run build:prod` 产出 `dist/`，Nginx 参考 [app-ui-vue/nginx.conf](app-ui-vue/nginx.conf)（本地参考监听 `8866`，history 回落 `index.html`，`/api/` 反代后端）；详见 [app-ui-vue/DEPLOYMENT.md](app-ui-vue/DEPLOYMENT.md) 与 [06 规范](docs/guideline/06-部署与运维规范.md)。
- **版本与蓝绿验证**：`GET /public/gateway/version` 返回 `version`/`versionCode`/视图路由版本与构建信息；兼容判定以 `versionCode` 为准，`APP_GATEWAY_VERSION`/`APP_GATEWAY_VERSION_CODE` 可覆盖。

## 贡献规范

1. 后端主体统一 Java（禁止新增 Kotlin）；Go 仅允许独立 Go module `dubbo-go-starter`/`dubbo-db-demo` 及同类轻量提供者；
2. 类与公共方法使用块注释，禁止行尾注释；用户可见文案全部走 i18n（后端 key + 中英资源，前端 `$t()`）；
3. 业务校验统一 `AssertUtil...i18n(...).throwIt()`；配置统一 `@ConfigurationProperties` + `tbs.{module}.enable`，禁止散落 `@Value` 与硬编码密钥；
4. Controller 只做接入与参数组装，业务规则在 Service；标准 CRUD 与前端管理页优先使用项目默认能力，禁止复制默认实现另起一套；
5. 公共契约改造遵循“新增方法 + 旧方法 `@Deprecated`”；接口返回统一 `AjaxResult`、`/public/**` 免认证、`/private/**` 必须认证；
6. 索引由真实查询驱动且仅声明在实体 `@Table(indexes=...)`，数据库不承担业务规则兜底；缓存名称必须使用常量；
7. 提交合并前必须对照 [07-Code-Review检查清单](docs/guideline/07-Code-Review检查清单.md) 完成自检；AI 仅做静态校验（不主动编译/构建/lint、不主动新增测试代码），运行期验证由开发者在实机完成；
8. 修改模块行为时同步更新该模块 README；新增长期约定先更新 [DEVELOPMENT_GUIDELINE.md](DEVELOPMENT_GUIDELINE.md) 与对应分册并记录变更。

完整铁律、例外边界与检查细则以 [DEVELOPMENT_GUIDELINE.md](DEVELOPMENT_GUIDELINE.md)、[docs/guideline/](docs/guideline/01-项目总览.md) 与 [07 检查清单](docs/guideline/07-Code-Review检查清单.md) 为准。

## 许可证

[Apache License 2.0](LICENSE)

---

**维护人**: abstergo　**最后更新**: 2026-12-26
