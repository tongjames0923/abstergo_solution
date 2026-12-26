# 快速上手（quick-start）

> 用途：面向第一次接触本项目的二开读者与第三方开发者，按“目标 → 步骤 → 验收”组织最短上手路径。
> 适用读者：二级/二次开发开发者、第三方客户端/服务端接入开发者、需要快速评估架构的维护者。
> 前置：可用的本地或测试环境，以及仓库源码；开始前建议浏览 [架构与开发规范说明](../architecture-and-development-guide.md) 的目录与[第 1 章](../architecture-and-development-guide.md#1-整体架构与关键路径)。
> 读完能做到：跑起本地基础链路并登录；完成一次可复制的 API 调用；知道第一次二开/第三方接入该走哪条路径。
> 事实基线：基于当前仓库源码、根 `pom.xml`、`etc/docker/docker-compose.yml`、`app/src/main/resources/application*.yml` 与 `app-ui-vue/package.json` 核对（最后核对：2026-12-26）。
> 范围边界：面向本地开发与快速验证；生产凭据、高可用拓扑、网关安全、容量规划不在本文展开，生产部署见 [06 部署与运维规范](../guideline/06-部署与运维规范.md)。

## 按目标选择路径

| 目标 | 建议时间 | 阅读顺序 | 验收结果 |
|------|----------|----------|----------|
| 跑起基础链路并登录后台 | 约 30 分钟 | [1-环境要求与数据库初始化](./01-environment.md) → [2-后端启动](./02-backend-start.md) → [3-前端启动](./03-frontend-start.md) | 后端 `:8083` 可访问、前端 `:9528` 可登录并拿到令牌 |
| 读懂架构与完成首次 API 调用 | 约 2 小时 | 上一步 + [4-首个 API 调用](./04-first-api-call.md) + [架构与开发规范说明](../architecture-and-development-guide.md) [第 1 章](../architecture-and-development-guide.md#1-整体架构与关键路径)、[第 2 章](../architecture-and-development-guide.md#2-目录与模块约定) | 能用 curl 登录、带令牌调用 `/private/**` 并说清请求链路与模块边界 |
| 完成一次简单二开 | 约 1 天 | [4-首个 API 调用](./04-first-api-call.md) → [5-首个业务功能](./05-first-business-feature.md) + [CRUD 默认能力指南](../crud-default-capabilities.md) + [07 检查清单](../guideline/07-Code-Review检查清单.md) | 按默认能力优先路径新增一个后台管理功能，完成自测与静态自检 |
| 第三方客户端/RPC 接入 | 按语言 1-2 小时 | [6-第三方接入](./06-third-party-integration.md) + [架构与开发规范说明 第 6 章](../architecture-and-development-guide.md#6-第三方开发者接入路径) | 选择 SDK / REST / Go 提供者路径并跑通最小调用，明确能力边界 |
| 把已有微服务方法配置成 HTTP 接口 | 约 1-2 小时 | [8-微服务转 HTTP 接口](./08-generic-api-http.md) → [泛化 API 架构方案](../generic-api-architecture-rethink.md) | 不改服务方代码、不写 Controller，登记参数后经 `/public 或 /private/genric/call/{apiId}` 调通并验证鉴权 |
| 多来源路由、跨来源实例全量盘点与数据处理器 | 约 1 小时 | [9-多来源路由与数据处理器](./09-provider-routing-and-data-handler.md) → [多来源路由使用指南](../object-provider-usage-guide.md) | 能用 `@RoutingRef`/`IRouteMeta` 寻址本地/远端实现、用贡献者探针全量盘点实例，并实现/调用 `ITableDataHandler` 完成 CSV 处理与模板下载 |

## 按角色快速入口

| 角色 | 先读什么 | 重点注意 |
|------|----------|----------|
| 后端二开开发者 | [01 环境](./01-environment.md) → [02 后端](./02-backend-start.md) → [04 API 调用](./04-first-api-call.md) → [05 首个业务功能](./05-first-business-feature.md)，再看 [03 功能模块规范](../guideline/03-功能模块开发规范.md)、[04 接口与上线规范](../guideline/04-接口设计与上线规范.md) | 标准 CRUD 优先默认能力；业务校验在 Service；文案走 i18n；索引来自查询 |
| 前端二开开发者 | [01 环境](./01-environment.md) → [03 前端](./03-frontend-start.md) → [04 API 调用](./04-first-api-call.md) → [05 首个业务功能](./05-first-business-feature.md)，再看 [05 前端规范](../guideline/05-前端开发规范.md) | 请求统一走 `request.js`；页面放 `views/`；动态路由/表单配置驱动；响应式走公共约定 |
| 第三方接入开发者 | [6-第三方接入](./06-third-party-integration.md) → [Java SDK](../../sdk/README.md)、[C# SDK](../../sdk-csharp/README.md) 或 [Go 轻量提供者指南](../go-dubbo-provider-guide.md)；已有 Dubbo 方法转 HTTP 看 [8-微服务转 HTTP](./08-generic-api-http.md) | Java/C# SDK 不实现刷新令牌；Go 提供者仅承载少量简单 RPC；泛化 API 只做单方法直出 |
| 排障/联调人员 | [7-常见问题排查](./07-troubleshooting.md) | 先按现象核对配置/容器/日志，不先改代码 |

## 项目内部特色能力（先知道有这些）

开始二开或接入前，建议先扫一眼本项目内建的可复用能力，避免重复造轮子或走错路径；完整说明与边界见 [架构与开发规范说明 1.5 节](../architecture-and-development-guide.md#15-项目内部特色能力速览)：

| 特色能力 | 对二开/接入的价值 | 详见 |
|----------|-------------------|------|
| **微服务转 HTTP 接口（泛化 API）** | **只做配置即可把任意标准 Dubbo 服务方法暴露成 HTTP 接口**：不写 Controller、网关不持接口 jar、服务方不改代码；支持命名式/位置式入参、参数自描述、`/public` 免认证与 `/private` 认证+预认证链 | [8-微服务转 HTTP 接口](./08-generic-api-http.md)、[泛化 API 架构方案](../generic-api-architecture-rethink.md) |
| **多来源路由 + 跨来源实例全量枚举** | 同一接口本地 Spring Bean 与 Dubbo 远端实例统一发现/按 `business`/`version` 寻址（`IRouteMeta` + `@RoutingRef`）；`IRegistryCenter` 逐来源全量枚举，`/public/provider/contributors` 可盘点全部实例 | [9-多来源路由与数据处理器](./09-provider-routing-and-data-handler.md)、[多来源路由使用指南](../object-provider-usage-guide.md) |
| **微服务数据处理器（ITableDataHandler）** | 跨本地/远端全量盘点处理器并按 `handlerId` 选用；CSV 上传解析、处理器校验、示例模板下载；内置用户导入/JSON 日志/远程统计处理器 | [9-多来源路由与数据处理器](./09-provider-routing-and-data-handler.md)、[app/README.md](../../app/README.md) |
| 默认 CRUD + 服务模板 + 表单配置自动生成 | 标准后台功能免手写四件套；`FormCreator` 可从 Controller 生成表单配置草稿再微调 | [5-首个业务功能](./05-first-business-feature.md)、[CRUD 默认能力指南](../crud-default-capabilities.md) |
| QueryEngine + 索引/数据库边界规则 | 注解驱动 SQL、通用 CRUD、多方言/多数据源；索引由查询驱动并只写 `@Table` | [03 功能模块规范](../guideline/03-功能模块开发规范.md)、[sql/README.md](../../sql/README.md) |
| 断言分级 + 模块化 i18n + 数据库动态消息 | 统一异常/断言与中英资源；数据库消息快照支持后台维护与刷新 | [i18n 实现说明](../i18n-implementation-guide.md) |
| 类型化载荷序列化信封 | 内部 MQ/Redis/CacheUtils 多态与泛型类型保真，HTTP 契约不启用 | [类型化载荷序列化说明](../typed-payload-serialization-guide.md) |
| 动态视图路由版本管理 + 蓝绿版本探针 | 路由版本历史/回滚、发布版本兼容判定与版本探针 | [dynamic-view-route/README.md](../../dynamic-view-route/README.md)、[04 接口规范](../guideline/04-接口设计与上线规范.md) |
| 事件编排 + MQ v2 + 推送消息中心 | 事件→订阅/条件→动作编排；记录驱动 MQ 模型；SSE/WS 信令与正文拉取分离 | [事件编排](../script-engine-event-orchestration.md)、[MQ v2](../mq-v2-design-outline.md)、[推送指南](../push-usage-guide.md) |
| 多语言 SDK + Go 轻量 Dubbo 提供者 | Java/C# SDK 对齐登录/消息/SSE/升级；Go 单二进制注册同一 Nacos 经泛化链路消费 | [6-第三方接入](./06-third-party-integration.md)、[sdk/README.md](../../sdk/README.md)、[Go 指南](../go-dubbo-provider-guide.md) |

## 本目录文件

1. [01-environment.md](./01-environment.md)：环境要求、Docker 依赖服务、数据库初始化
2. [02-backend-start.md](./02-backend-start.md)：主应用启动、可选服务、配置与启动验收
3. [03-frontend-start.md](./03-frontend-start.md)：管理后台启动、代理配置、构建与登录
4. [04-first-api-call.md](./04-first-api-call.md)：统一响应、登录换令牌、私有接口调用、错误码
5. [05-first-business-feature.md](./05-first-business-feature.md)：标准后台功能二开步骤与验收
6. [06-third-party-integration.md](./06-third-party-integration.md)：Java/C# SDK、REST API、Go 轻量提供者接入与选型
7. [07-troubleshooting.md](./07-troubleshooting.md)：启动、登录、接口、中间件常见现象排查
8. [08-generic-api-http.md](./08-generic-api-http.md)：微服务方法转 HTTP 接口（泛化 API）配置、调用与迁移
9. [09-provider-routing-and-data-handler.md](./09-provider-routing-and-data-handler.md)：多来源路由、跨服务实例全量枚举与 ITableDataHandler 数据处理器（CSV 导入/模板/校验）

## 公共约定

- 本文所有命令以仓库根目录 `abstergo_solution/` 为当前目录（命令块内另有说明除外）；Windows 下建议使用 Git Bash/WSL 执行带重定向的 SQL 导入命令。
- 文中示例地址、账号、密码均来自本地 `etc/docker/docker-compose.yml` 与本地 `application-*.yml` 的默认值，**仅用于本地开发**；生产环境必须替换为独立凭据并通过 Nacos/环境变量/密钥管理注入。
- 版本、端口、命令以当前仓库源码与配置为准；若与其它文档不一致，先以源码/POM/配置核对，再参考 [架构与开发规范说明](../architecture-and-development-guide.md) 的“事实来源优先级”。
- 不把其他项目的文档说明、命令、端口、配置或表结构直接用于本项目。
