# 微服务转 HTTP 接口：泛化 API 配置与调用

> 用途：说明如何**只做配置、不改服务方代码、不向网关提供接口 jar**，把任意按标准 Dubbo 语义发布的微服务方法声明成 HTTP 接口。
> 适用读者：已有 Java/Go Dubbo 提供者，希望把方法以 HTTP + JSON 形式开放给前端、第三方或低代码/脚本调用的后端开发者与第三方接入者。
> 前置：已完成 [1-环境](./01-environment.md)～[3-前端启动](./03-frontend-start.md)，本地 `app` 在 `http://127.0.0.1:8083` 可访问；了解 [4-首个 API 调用](./04-first-api-call.md) 的令牌与 `AjaxResult`。
> 读完能做到：把已有 Dubbo 服务方法登记为泛化 API；使用 `/public/genric/call/{apiId}` 或 `/private/genric/call/{apiId}` 以命名式/位置式 JSON 调用；读懂元数据端点与统一错误；判断何时用泛化 API、何时改回 Controller/Service。
> 事实基线：`SystemGenericApiEntity`、`SystemGenericApiParamEntity`、`AbstractGenericInvokeController`、`GenericArgumentAssembler`、`ConfiguredGenericApiInstance`、`GenericReferenceHolder`、`GenericApiServiceImpl`，以及 [泛化调用架构方案](../generic-api-architecture-rethink.md)（最后核对：2026-12-26）。
> 范围边界：本文是配置与调用教程；完整设计取舍、实测记录与待排期能力见 [泛化调用架构方案](../generic-api-architecture-rethink.md)；文中命令、curl 与运行结果需在开发者本地环境实机验证，不改变项目静态校验边界。

## 0. 能力定位：它解决什么问题

| 场景 | 是否推荐 |
|------|----------|
| 已有一个标准 Dubbo 提供者方法，想快速暴露成 HTTP JSON 给前端/第三方/低代码调用 | **推荐**：登记 API 与入参定义即可，网关无需接口 jar、服务方无需自定义契约 |
| 临时小模块或 Go 轻量提供者（`:20001`）注册到同一 Nacos 后希望被 HTTP 调用 | **推荐**：同样按标准 Dubbo 发布，由泛化链路消费（Java 网关到 Go 的端到端实测以开发者复核为准） |
| 需要组合多个微服务、业务编排、聚合结果、复杂校验、权限/审计策略 | **不推荐**：仍应写 `app` 的 Controller + Service（见 [架构与开发规范说明 第 5 章](../architecture-and-development-guide.md#5-二次开发实现路径与选型建议)） |
| 把高敏感内部 Dubbo 方法裸暴露出去 | **不允许**：必须评估鉴权（`/private`、`need_auth`、`pre_auth_beans`）与网络边界，敏感方法不要登记为匿名可调用 |

核心承诺：**`sys_generic_api` + `sys_generic_api_param` 登记即契约**。HTTP 请求在网关侧被装配为 Dubbo 泛化 `$invoke` 的 `(methodName, paramTypes, args)`，远端方法返回值本体成为 `AjaxResult.data`。

## 1. 工作原理与核心组件

```mermaid
flowchart LR
    C["调用方<br/>HTTP JSON + 可选 token"] --> EP["常入口<br/>/public/genric/call/{apiId}<br/>/private/genric/call/{apiId}"]
    EP --> CTRL["AbstractGenericInvokeController<br/>+ GenricInvokeController / PublicGenricInvokeController"]
    CTRL --> LOADER["GenericApiConfigLoader<br/>实体 → 中立模型 GenericApiConfig"]
    CTRL --> ASSEMBLE["GenericArgumentAssembler<br/>命名式/位置式 JSON → paramTypes + args"]
    CTRL --> INST["ConfiguredGenericApiInstance<br/>鉴权/预认证 + 泛化调用编排"]
    INST --> HOLDER["GenericReferenceHolder<br/>ReferenceConfig&lt;GenericService&gt;（按 interfaceName#business 缓存）"]
    HOLDER --> DUBBO["Dubbo 原生发现/路由/负载均衡/集群容错"]
    DUBBO --> PROV["标准 Dubbo 提供者（Java / Go）<br/>hessian2 或兼容协议"]
    LOADER --> DB[("sys_generic_api<br/>sys_generic_api_param")]
```

| 组件 | 位置 | 职责 |
|------|------|------|
| 管理控制器 | [app/.../GenericApiController.java](../../app/src/main/java/com/tbs/app/controller/privates/dev/GenericApiController.java) | 配置查询/保存/启停/存取入参定义 |
| 新调用入口（私有/公开） | `GenricInvokeController`、`PublicGenricInvokeController`（位于 app `controller/privates/dev`、`controller/publics`） | 分别映射 `/private/genric`、`/public/genric`，委托 `AbstractGenericInvokeController` |
| 抽象调用控制器 | [web/web-generic-impl/.../AbstractGenericInvokeController.java](../../web/web-generic-impl/src/main/java/com/tbs/web/generic/AbstractGenericInvokeController.java) | 定义 `POST /call/{apiId}`、`GET /meta/{apiId}` |
| 配置加载器 | [GenericApiConfigLoader.java](../../app/src/main/java/com/tbs/app/service/GenericApiConfigLoader.java) | 读取主表 + 入参子表并映射为中立配置 |
| 实参装配器 | [GenericArgumentAssembler.java](../../web/web-generic-impl/src/main/java/com/tbs/web/generic/GenericArgumentAssembler.java) | 命名式/位置式 body → 登记类型数组 + 实参数组；不猜类型 |
| 泛化调用目标 | [ConfiguredGenericApiInstance.java](../../web/web-generic-impl/src/main/java/com/tbs/web/generic/ConfiguredGenericApiInstance.java) | 登录/预认证断言、引用获取、`$invoke`、响应/异常收敛 |
| 引用缓存 | [GenericReferenceHolder.java](../../web/web-generic-impl/src/main/java/com/tbs/web/generic/GenericReferenceHolder.java) | 按 `interfaceName#business` 缓存泛化引用，停机统一释放 |
| 新管理页面 | [app-ui-vue/src/views/admin/generic-api-config/index.vue](../../app-ui-vue/src/views/admin/generic-api-config/index.vue) + [api/generic-api-config.js](../../app-ui-vue/src/api/generic-api-config.js) | 泛化 API 配置、参数维护与试调用 |

> 旧入口 `POST /public/genric/invoke`、`/private/genric/invoke` 及其“信封式”双层结果仍保留以兼容旧调用方，但旧实现类已标 `@Deprecated`，**新接入一律使用 `/call/{apiId}`**。详见[第 6 节](#6-响应错误与排错)。

## 2. 10 分钟试通内置 Demo

内置演示提供者位于 `logging-impl`（接口和实现都不在网关 classpath 中，正好验证“零 jar”），以 `group=demo` 发布；演示登记数据在 [etc/sql_file/demo_generic_api.sql](../../etc/sql_file/demo_generic_api.sql)。

### 2.1 准备

1. 后端 `app` 已启动在 `:8083`（[2-后端启动](./02-backend-start.md)）。
2. 按 [2-后端启动：可选服务](./02-backend-start.md) 启动日志服务（`logging/logging-impl`；其中发布演示提供者 `IStandaloneDemoService`，`group=demo`）。
3. 数据库准备（仅本地/测试环境）：
   - 若数据库由当前代码的 `jkit.sql.auto` 自动建表，或已包含 `business` 列与 `sys_generic_api_param` 表，**不要**重复执行升级脚本；
   - 若是缺少新结构的存量库，先执行增量脚本：`mysql -h127.0.0.1 -uroot -p123456 core_app < etc/sql_file/upgrade_sys_generic_api.sql`；
   - 导入演示登记（仅测试库，含固定主键，不要重复导入/不要用于生产）：

```bash
mysql -h127.0.0.1 -uroot -p123456 core_app < etc/sql_file/demo_generic_api.sql
```

> 演示脚本包含多条演示 API（`DEMO.STANDALONE.*`）：`PING`/`ECHO_ONE`/`ECHO_TIMES`/`SUM`/`TRANSFORM`/`FILTER`/`STATUS`/`ROUND` 为 `need_auth=0`，可从 `/public` 入口调用；`ECHO_AUTH` 为 `need_auth=1` 且配置 `AccountActived` 预认证，只能走 `/private` 且需要登录令牌。演示行的 `business` 均为 `demo`，对应日志演示服务发布的 `group=demo`。

### 2.2 调用样例（Bash / Git Bash；PowerShell 可用 `curl.exe`）

```bash
# 无参方法（建议传空 JSON 对象，避免部分客户端不发 Content-Type 导致 415）
curl -X POST http://127.0.0.1:8083/public/genric/call/DEMO.STANDALONE.PING \
  -H 'Content-Type: application/json' -d '{}'

# 命名式入参（推荐：按参数名匹配，可读性好）
curl -X POST http://127.0.0.1:8083/public/genric/call/DEMO.STANDALONE.SUM \
  -H 'Content-Type: application/json' -d '{"a":1,"b":2}'

# 位置式入参（数组长度必须等于登记参数个数）
curl -X POST http://127.0.0.1:8083/public/genric/call/DEMO.STANDALONE.SUM \
  -H 'Content-Type: application/json' -d '[1,2]'

# POJO 参数（对象按 JSON 传，服务端按真实方法签名还原）
curl -X POST http://127.0.0.1:8083/public/genric/call/DEMO.STANDALONE.TRANSFORM \
  -H 'Content-Type: application/json' \
  -d '{"payload":{"code":"C1","name":"item","qty":2,"amount":"1.5","tags":["A","B"]}}'

# 泛型集合参数：登记类型为擦除后的 java.util.List，元素由服务端还原
curl -X POST http://127.0.0.1:8083/public/genric/call/DEMO.STANDALONE.FILTER \
  -H 'Content-Type: application/json' \
  -d '{"payloads":[{"code":"C1","tags":["A"]},{"code":"C2","tags":["B"]}],"tag":"A"}'

# 入参元数据：前端据此自动渲染表单与预填 example
curl http://127.0.0.1:8083/public/genric/meta/DEMO.STANDALONE.FILTER
```

需认证的登记项（先按 [4-首个 API 调用](./04-first-api-call.md) 登录取得 `<token>`）：

```bash
curl -X POST http://127.0.0.1:8083/private/genric/call/DEMO.STANDALONE.ECHO_AUTH \
  -H 'Authorization: <token>' \
  -H 'Content-Type: application/json' \
  -d '{"message":"hi","times":2}'
```

成功响应形如 `{ "code": 200, "message": "操作成功", "data": <远端方法返回值本体> }`；版本探针或响应结构如有差异，以当前服务端实际返回为准。

### 2.3 验收

- [ ] 至少一个 `/public/genric/call/{apiId}` 调用返回 `code=200`，`data` 为远端方法的返回值。
- [ ] 命名式与位置式 body 均可调用同一登记项（或至少一种符合参数登记规则的方式成功）。
- [ ] `/public/genric/meta/{apiId}` 返回按顺序排列的入参定义。
- [ ] 用无令牌访问 `/private/genric/call/...` 被拒绝；登录后带令牌调用 `ECHO_AUTH` 成功。

## 3. 登记并调用自己的微服务方法

### 3.1 服务方要求

1. 提供者按**标准 Dubbo 语义**发布（Java：`@DubboService(group = "...")`；Go：`dubbo-go-starter` 的 `service.json` 声明 `services[].group` 等），不依赖本项目的任何自定义接口；
2. 网关 classpath 不需要目标接口 jar；
3. 明确目标方法名与签名，登记/调用时类型与签名必须一致；Java 提供者可凭精确参数类型定位同名重载，Go 轻量提供者不支持同名重载。

### 3.2 配置字段

**主表 `sys_generic_api`**（一行一个可调用 API）：

| 字段 | 含义 | 要点 |
|------|------|------|
| `apiId` | API 唯一业务标识，用于 HTTP 路径 | 一旦被调用方使用应保持稳定 |
| `apiName` | 展示名称 | 仅管理与错误提示 |
| `appName` | 提供者应用名（登记/展示） | 新链路路由按接口名 + `business` 交给 Dubbo，不用 `appName` 选择实例 |
| `business` | 业务分区，映射 Dubbo `group` | 留空只匹配未声明 group 的提供者；提供者带 group 时必须填写相同值；要不限分区显式填 `*` |
| `interfaceName` | 提供者接口全限定名 | 必须与发布接口一致 |
| `methodName` | 方法名 | 与提供者方法名一致 |
| `needAuth` | 是否需要登录认证 | `true` 时不允许从 `/public` 入口调用；私有入口需登录令牌 |
| `version` | **业务配置版本** | 不映射 Dubbo 服务版本；用于区分登记批次，请求 `?version=` 与登记不一致（双方均非空）时报错 |
| `preAuthBeans` | 预认证 Bean 标识列表（逗号分隔） | 可选，如 `AccountActived`、`DeveloperUse`、`SuperAdmin`；可通过 `GET /private/admin/generic-api/allPreAuth` 查询可用值 |
| `flag` | 启用状态 | 通过启用/禁用接口切换；仅启用且存在的配置可调用 |

**子表 `sys_generic_api_param`**（一行一个入参，顺序即方法签名顺序）：

| 字段 | 含义 | 要点 |
|------|------|------|
| `paramOrder` | 参数位置，从 `0` 开始 | 保存时按行序重算/校验连续不重复；调用装配按它排序 |
| `paramName` | 参数名（命名式入参用） | 可留空，但留空后只能位置式调用；同一 API 下非空名称不能重复；命名式调用对所有参数都要求非空名称 |
| `paramType` | 擦除后的 JVM 声明类型 | 见 3.4；不能为空 |
| `requiredFlag` | 是否必填 | 缺失/`null` 且必填时报错 |
| `description` | 参数说明 | 随 `/meta` 透出，供表单渲染 |
| `example` | 示例值（JSON 字面量文本） | 随 `/meta` 透出，供试调用表单预填 |

### 3.3 管理页面与管理接口

推荐路径：管理后台「**泛化API配置**」页面（`views/admin/generic-api-config/index.vue`），一个弹窗同时填写 API 声明与入参定义，保存后可按 `/meta` 信息试调用；旧页面「泛化API管理」（`views/admin/generic-api`）对应旧 `/invoke` 链路，不要用于新接入。

- 菜单/路由：通过路由管理新增（`path=generic-api-config`、`component=/admin/generic-api-config/index.vue`、菜单 key `view.menu.develop.generic.api.config`），或执行 [route_generic_api_config.sql](../../etc/sql_file/route_generic_api_config.sql)（以当前生效路由版本为锚点，可重复执行）；菜单元数据、按钮文案已在 i18n 资源中。
- 权限：新调用入口属 `/private/genric/**`（需登录且账号激活），另按项目权限治理要求在权限管理中登记 API 权限点（type=3）；匿名入口 `/public/genric/**` 仅允许 `need_auth=false` 的登记项。

核心管理接口（均需登录，位于 `/private/admin/generic-api`）：

| 方法 | 路径 | 用途 |
|------|------|------|
| GET | `/params/{apiId}` | 读取整组入参定义（按顺序） |
| POST | `/saveWithParams` | 同一事务保存 API 声明并整组替换入参定义 |
| POST | `/delete/{id}` | 删除 API 配置并联动清除入参登记 |
| POST | `/enable/{apiId}`、`/disable/{apiId}` | 启停 API |
| GET | `/allPreAuth` | 列出可用预认证标识 |
| POST | `/query` / `/get/{id}` / `/save` | 通用配置查询/读取/保存 |

`saveWithParams` 请求体结构（示例仅演示字段，名称按实际业务替换）：

```json
{
  "apiConfig": {
    "apiId": "ORDER.QUERY_SUMMARY",
    "apiName": "订单汇总查询",
    "appName": "order-service",
    "business": "order",
    "interfaceName": "com.example.order.api.OrderQueryService",
    "methodName": "summary",
    "needAuth": true,
    "version": 1,
    "preAuthBeans": "AccountActived",
    "description": "按店铺汇总订单"
  },
  "params": [
    {
      "paramOrder": 0,
      "paramName": "shopId",
      "paramType": "java.lang.Long",
      "requiredFlag": true,
      "description": "店铺 ID",
      "example": "10001"
    }
  ]
}
```

### 3.4 坐标、类型与请求体规则

**坐标语义（按当前实测定版）**：

- `business` 对应 Dubbo `group`：`business` 为空 → 只匹配未声明 group 的提供者；`business` 等于 provider 的 group → 命中；`*` 表示不限制 group。**提供者用 group 发布时，登记行必须填匹配的 `business`**。
- `version` 是业务配置版本，不是 Dubbo 服务版本，也不参与引用坐标；Dubbo 版本/分组路由、实例发现、负载均衡、集群容错由 Dubbo 原生链处理。
- 新链路下 Dubbo 侧默认负载均衡 `random`、集群容错 `failover` + 重试 `retries=2`（受全局配置控制）；**按单个 API 配置 loadbalance/cluster/retries 的能力当前未提供**，非幂等接口上线前需评估全局重试影响；条件路由/标签灰度透传等按 [泛化调用架构方案](../generic-api-architecture-rethink.md) 的现状说明执行。

**参数类型登记口径**：

| 类型 | 登记写法 | 示例 |
|------|----------|------|
| 基本类型 | Java 关键字（不要写包装类） | `long`、`int`、`boolean` |
| 对象 / 集合 | 擦除后的 JVM 类名，不写泛型串 | `java.lang.String`、`java.util.List`、`com.example.Dto` |
| 枚举 | 枚举全限定名 | `com.example.StatusEnum`（调用时传枚举名字符串，如 `"RUNNING"`） |
| 高精度数字 | 全限定名 | `java.math.BigDecimal` |

- 集合/POJO 以 JSON 对象或数组传入，由服务端（`PojoUtils.realize` 或 Go 侧 `mapstructure` 还原）还原成声明类型；因此泛型元素类型和集合元素类型不要写进 `paramType`。
- 同名重载：Java 提供者按「方法名 + 精确参数类型数组」可区分；Go 轻量提供者不支持同名重载。

**请求体规则**（`GenericArgumentAssembler` 严格执行，**不猜类型**）：

| 情形 | 行为 |
|------|------|
| 命名式 JSON 对象 `{ "a": 1, "b": 2 }` | 按登记顺序取与 `paramName` 同名的值；缺少必填参数报错；出现未登记键报错；参数名为空时不能走命名式 |
| 位置式 JSON 数组 `[1, 2]` | 数组长度必须等于登记参数个数，否则报参数个数不匹配；按下标使用登记类型 |
| 登记为无参方法，body 为空/`{}`/`[]` | 正常调用，无参数 |
| 登记有参数但 body 为空/`{}`/`[]` | 全部参数非必填则各传 `null`；任一必填则报必填缺失 |
| 未登记任何参数但 body 非空 | 报「参数定义缺失」，不会按值猜类型 |
| body 类型与登记方式不匹配（如用数组调命名式） | 报请求体格式不支持 |

## 4. 鉴权与 `need_auth` / `pre_auth_beans`

- **分区与入口**：
  - `/public/genric/call/{apiId}`：免登录入口，只允许加载 `need_auth=false` 的登记项；配置为 `need_auth=true` 的 API 从该入口调用会在加载配置时被拒绝。
  - `/private/genric/call/{apiId}`：需登录令牌（`Authorization: <token>`）；控制器类级要求账号激活（`@PreAuthorize("@preAuthUtils.accountActived")`），并执行 API 配置的 `pre_auth_beans` 预认证链。
- **`pre_auth_beans`**：按配置逗号分隔逐个执行，可组合 `AccountActived` / `DeveloperUse` / `SuperAdmin` 等；具体可用标识以 `GET /private/admin/generic-api/allPreAuth` 返回为准。
- **建议**：对外或跨信任域调用优先走 `/private` 并设 `need_auth=true`；对外公开方法只开放确需匿名的只读/低敏 API，并在登记前确认业务可接受匿名调用。

## 5. 与 Go 轻量提供者配合

- Go 提供者只需按标准 Dubbo 发布（同一 Nacos；仅 `dubbo://` TCP + hessian2，`service.json` 中 `services[].group` 对应登记行 `business`），即可出现在 Dubbo Admin 并接入泛化调用链路；
- 参数登记口径与 3.4 一致，但 **Go 实现的真实方法签名必须与 `service.json` 一致**：Java provider 侧按 `$invoke` 的 `types` 与反射真实泛型还原，Go provider 的 `generic_service` filter 会忽略 `$invoke` 的 `types` 数组、按 Go 方法真实参数类型还原（`mapstructure`），因此不允许用 `[]interface{}` 模糊签名；两侧声明要同步维护（改一处必须同步另一处）；
- Go 侧不产出也不维护 `sys_generic_api` / `sys_generic_api_param` 登记数据，参数元信息仍以本项目数据库登记为唯一真源；
- 验证状态：Go 提供者到 Dubbo 泛化客户端/网关的端到端实测仍在开发者侧复核中；上线前用 `POST /private/genric/call/{apiId}` 实机验证，详见 [Go 提供者指南](../go-dubbo-provider-guide.md)。

## 6. 响应、错误与排错

### 6.1 响应与异常

- **成功**：`AjaxResult.data` 直接是远端方法返回值本体（单层结构，不再包 `ApiInvokeResultVo` 双层 successFlag）；执行耗时由前端/调用方计时，失败耗时与完整堆栈记录在网关日志。
- **失败**：参数/鉴权/引用构建/远端执行异常统一抛给全局异常处理，返回非 200 业务码 + i18n 文案；远端 `GenericException` 的干净业务描述从 `exceptionClass`/`exceptionMessage` 读取并限长，不在响应中暴露整段服务端堆栈。

### 6.2 常见现象排查

| 现象 | 答案/原因 | 排查顺序 |
|------|-----------|----------|
| `No provider available` / 找不到提供者 | 提供者未启动、未注册同一 Nacos，或 `business` 与提供者 group 不匹配（尤其 `business` 留空但提供者带 group） | ① 确认提供者进程和注册中心；② 核对 `business` 与 `service.json`/`@DubboService(group=...)`；③ 需要不限则显式设 `*`；④ 确认接口/方法签名与登记一致 |
| 报 `METHOD_NOT_FOUND` / 方法不存在 | 方法名或参数类型登记错误（基本类型写成包装类、集合写了泛型串、重载签名不匹配） | 对照提供者真实方法签名逐项修正 `methodName` / `paramType`，集合与对象用擦除 FQCN，基本类型用关键字 |
| 报 `GENERIC.API.PARAM_DEF_MISSING` | 有参方法未登记参数就调用，或参数登记为空却传了 body | 在参数子表登记入参定义，或检查目标方法是否真的无参 |
| 报参数必填/未知键/个数不匹配 | body 与登记不一致：缺必填、命名式含未登记键、数组长度不等、参数名未登记却用命名式 | 对照 `/meta/{apiId}` 与登记行；命名式补齐 `paramName`，位置式保证数组长度与顺序 |
| 报 `GENERIC.API.API_VERSION_NOT_FOUND` | 请求 `?version=` 与登记 `version` 不一致（双方均非空） | 去掉请求 version，或按登记的版本号调用 |
| 403/401、匿名调用失败 | 用了 `/public` 却登记 `need_auth=true`；或走 `/private` 缺少有效登录令牌/账号未激活；或预认证 Bean 不满足 | 对外公开则改为 `need_auth=false`；否则用 [4-首个 API 调用](./04-first-api-call.md) 获取令牌并检查 `pre_auth_beans`、权限点登记 |
| 管理页面看不到「泛化API配置」 | 路由/菜单未登记，或误看旧「泛化API管理」页面 | 用路由管理新增 `generic-api-config` 或执行 `route_generic_api_config.sql`；确认使用新页面；按需登记 API 权限点（type=3） |
| 调用报 500 / 响应 message 有远端异常 | 远端业务异常被统一收敛为错误响应，完整堆栈在网关日志 | 查网关日志中的 `apiId`、耗时与堆栈；核对远端提供者日志；必要时回退到业务 Controller+Service 做编排 |

## 7. 新旧入口与迁移、边界

- **新入口**：`POST /private|/public/genric/call/{apiId}`、`GET /private|/public/genric/meta/{apiId}`；响应单层，参数元信息来自 `sys_generic_api_param`；`version` 仅业务配置版本。
- **旧入口**：`POST /public/genric/invoke`、`/private/genric/invoke`（信封式 `HttpInvokeForm` + `ApiInvokeResultVo` 双层成功标志、调用方自带 `exceptdClassName`、按 `apiId` 调用）保留兼容、行为不变；旧实现类与入口已标记弃用，**只用于已有调用方，不要在新接入中使用**（路径中的 `genric` 为既有拼写，保持原样不要改成 `generic`）。
- **迁移**：存量库执行 `upgrade_sys_generic_api.sql`（新增 `business`、建参数子表，旧入口不受影响）→ 在新页面或用脚本逐 API 补参数登记与 `business` → 调用方按 API 粒度从 `/invoke` 切到 `/call` → 未切换的旧调用保持可用；迁移完成后再评估清理旧链路。
- **当前边界/待办**：新入口未补 Swagger 注解，以 `GET .../meta/{apiId}` 自描述；按单个 API 配置 `loadbalance`/`cluster`/`retries`、标签灰度透传等尚未实现（按 [泛化 API 架构方案](../generic-api-architecture-rethink.md) 后续排期）；管理接口的菜单/API 权限点需按部署登记；Go 提供者端到端调用以实机复核为准。

## 8. 自检清单

- [ ] 提供者按标准 Dubbo 语义发布且已注册到同一 Nacos；`business` 与提供者 group 匹配（或显式 `*`）。
- [ ] `interfaceName` / `methodName` / `paramType` / `paramOrder` 与真实签名一致；集合/对象用擦除 FQCN，基本类型用关键字。
- [ ] `need_auth` 与入口匹配：`need_auth=true` 只走 `/private` 且带令牌；匿名入口只登记公开低敏方法。
- [ ] 入参必填、示例、说明已补全，命名式/位置式 body 至少验证一种。
- [ ] 已登记菜单/路由与必要的 API 权限点（type=3），并核对旧/新页面未混用。
- [ ] 按 [07-Code-Review检查清单](../guideline/07-Code-Review检查清单.md) 完成静态核对；运行期调用结果由开发者实机验证。

## 检查题

问题：给一个已有 Java 微服务加一个 HTTP 接口，最省改动的做法是什么？
答案：确认方法按标准 Dubbo 发布后，在泛化 API 配置中登记 `apiId`、`business`（group）、接口全限定名、方法名和入参定义，然后用 `/private/genric/call/{apiId}` 或 `/public/genric/call/{apiId}` 调用；不需要写 Controller，也不需要把接口 jar 放进网关。
为什么：新链路通过数据库登记的参数定义装配 Dubbo 泛化 `$invoke`，网关 classpath 不依赖目标接口类；如涉及多接口编排/聚合/业务校验则不适用，应写 app Controller+Service。

问题：`business` 留空与填 `*` 有什么区别？
答案：留空只匹配未声明 Dubbo group 的提供者；要匹配任意 group 必须显式登记 `*`。
为什么：Dubbo `UrlUtils.shouldMatch` 对空 group 消费者只匹配同样未声明 group 的提供者；提供者用 `group` 发布时，登记行必须填写匹配的 `business`，否则找不到提供者。

问题：调用返回 `code≠200` 且提示参数错误，应该先去改提供者吗？
答案：先对照 `/meta/{apiId}` 和登记行检查请求体/类型；多数是登记缺失、必填缺失、未知键或类型口径不对。
为什么：泛化链路装配阶段不猜类型，参数定义是唯一真源；`PARAM_DEF_MISSING`、`PARAM_REQUIRED`、`PARAM_UNKNOWN`、`PARAM_COUNT_MISMATCH` 均在入口直接拒绝，只有排除登记问题后才排查远端执行异常。
