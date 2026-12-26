# 第三方开发者接入

> 适用读者：要在 Java/.NET 宿主应用、其他语言服务端或独立 Go 进程中接入本平台的开发者。
> 前置：后端 `app` 已启动（本地 `http://127.0.0.1:8083`）；已阅读 [4-首个 API 调用](./04-first-api-call.md) 理解令牌与统一响应。
> 读完能做到：在 REST API、Java SDK、C# SDK、Go 轻量 Dubbo 提供者之间做出选择，跑通对应最小路径并明确能力边界。
> 事实基线：[Java SDK README](../../sdk/README.md)、`sdk/pom.xml`、[C# SDK README](../../sdk-csharp/README.md)、[Go 轻量提供者指南](../go-dubbo-provider-guide.md)、`app/src/main/resources/application-tbs.yml`（最后核对：2026-12-26）。
> 范围边界：本文只讲接入选型与最短步骤；架构与规范取舍见 [架构与开发规范说明 第 6 章](../architecture-and-development-guide.md#6-第三方开发者接入路径)；SDK/Go 套件完整 API 以 [Java SDK README](../../sdk/README.md)、[C# SDK README](../../sdk-csharp/README.md)、[Go 轻量提供者指南](../go-dubbo-provider-guide.md) 为准。

## 1. 先选接入方式

| 场景 | 推荐方式 | 不适用/注意 | 权威文档 |
|------|----------|-------------|----------|
| Java 宿主需要登录（密码/企微/第三方）、推送消息中心、SSE 订阅、应用升级检查与下载 | Java SDK（纯 OkHttp + Jackson + SLF4J，无 Spring 依赖） | 坐标当前为 `com.tbs:sdk:1.0-SNAPSHOT`（版本跟随仓库快照）；SDK 不实现刷新令牌；升级只检查+下载，不执行安装脚本 | [sdk/README.md](../../sdk/README.md) |
| .NET 宿主（`.NET Framework 4.6.2+` / `.NET 6/8`）需要上述能力 | C# SDK（`netstandard2.0`，`TbsSdk`） | 令牌为裸 token 请求头；405/468 触发 `SessionExpired` 由宿主重新登录；升级下载由宿主处理安装 | [sdk-csharp/README.md](../../sdk-csharp/README.md) |
| 任意语言/服务端只需要调用平台业务 API | REST API（统一登录 + `/private/**`） | 需要遵守 `AjaxResult` 与错误码语义；405/468 需引导重新登录；生产关闭 Knife4j 文档 | [04 接口与上线规范](../guideline/04-接口设计与上线规范.md)、[app/README.md](../../app/README.md) |
| 已有标准 Dubbo 微服务方法，想零改造通过 HTTP JSON 开放给第三方 | **泛化 API**：登记 `sys_generic_api` + 入参定义后调用 `/public 或 /private/genric/call/{apiId}` | 只做单方法直出，不做编排/聚合；参数类型/顺序以登记为准，提供者 `group` 必须与 `business` 匹配；`need_auth=true` 只能走 `/private`；旧 `/invoke` 不用于新接入 | [8-微服务转 HTTP 接口](./08-generic-api-http.md)、[泛化 API 架构方案](../generic-api-architecture-rethink.md) |
| 少量简单 Dubbo 方法、不想新建 Spring Boot 工程，想单二进制交付并注册到同一 Nacos | Go 轻量提供者（`dubbo-go-starter` + `service.json`） | 仅 `dubbo://`(TCP)+hessian2、无 IDL；不承载 Spring 生态能力（i18n/断言/缓存/事务），无数据库能力，不产出容器/部署脚本，不产出 `sys_generic_api` 辅助产物 | [go-dubbo-provider-guide.md](../go-dubbo-provider-guide.md)、[dubbo-go-starter/README.md](../../dubbo-go-starter/README.md) |
| 需要完整平台业务能力/自定义后台功能 | 在仓库内扩展 `app` 及业务模块（见 [5-首个业务功能](./05-first-business-feature.md)） | 不要在第三方进程复制业务表、绕过权限与审计 | [架构与开发规范说明](../architecture-and-development-guide.md) |

## 2. Java SDK 最短路径

坐标（以 [sdk/pom.xml](../../sdk/pom.xml) 为准）：

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>sdk</artifactId>
    <version>1.0-SNAPSHOT</version>
</dependency>
```

最小示例（本地联调；账号密码仅示例，生产用环境变量/密钥管理）：

```java
import com.tbs.sdk.TbsClient;

try (TbsClient client = TbsClient.create("http://127.0.0.1:8083")) {
    // 会话失效（405/468）回调：宿主在此引导重新登录
    client.onSessionExpired((code, message) -> System.out.println("会话失效，请重新登录: " + message));

    // 登录后令牌由 TokenManager 自动注入后续请求
    var token = client.login().loginByPassword("admin", "123456");

    // 推送消息中心与 SSE 订阅（按需）
    var unread = client.push().unreadCount();
    // String userId = String.valueOf(client.login().getUserInfo().getId());
    // client.startPush(userId, listener);

    // 应用升级检查与下载（按需）
    // var result = client.update().checkUpgrade("my-app", AppPlatform.WINDOWS, 100L);

    client.logout();
}
```

- 构造与超时、令牌头字段、语言头、SSE 重连参数通过 `SdkConfig`（Builder 不可变）配置；
- 能力入口：`login()`（多授权/用户信息/登出）、`push()`（消息中心）、`sse()`/`startPush(...)`（SSE 订阅）、`update()`（公开或管理端升级检查与多镜像下载）；
- **边界**：不实现刷新令牌，405/468 归类为需要重新登录（`SdkReloginRequiredException` 及 `SessionExpiredListener`）；不负责安装包安装执行与本地版本管理（由宿主或 [updater](../../updater/README.md) 承担）；
- 完整示例、配置项和类清单见 [sdk/README.md](../../sdk/README.md)。

## 3. C# SDK 最短路径

工程位置 `sdk-csharp/`（`netstandard2.0` 类库，`.NET Framework 4.6.2+` / `.NET 6/8`），命名空间 `TbsSdk`：

```csharp
using TbsSdk;
using TbsSdk.Configuration;

var options = new TbsSdkOptions
{
    BaseUrl = "http://127.0.0.1:8083",
    Language = "zh_CN",
    Timeout = TimeSpan.FromSeconds(30)
};

using var sdk = new TbsSdkClient(options);
sdk.SessionExpired += (sender, e) =>
    Console.WriteLine($"会话失效 code={e.Code}，请重新登录: {e.Message}");

var token = await sdk.LoginAsync("admin", "123456");       // 密码登录，示例凭据仅本地使用
var user = await sdk.Auth.GetUserInfoAsync();

// 公开/私有接口：私有接口自动注入 Authorization；也可用泛化方法调用业务接口
var grants = await sdk.Http.GetAsync<List<LoginGrantDescriptor>>("/public/user/login-grants");

// 按需开启 SSE 推送与消息中心
// sdk.StartPush(user.Id?.ToString());
// var page = await sdk.Messages.FetchMessagesAsync(limit: 20);
```

- 支持多授权登录（密码/企业微信/第三方/自定义 grantType）、统一 `AjaxResult` 解包与错误码异常体系、SSE 签票/重连/心跳、消息中心、应用升级检查与下载；
- **边界**：令牌为不透明裸串，`Authorization: <token>`（无 Bearer 前缀）；405/468 触发 `SessionExpired` 由宿主重新登录；升级只检查与下载；
- 完整 API 与结构见 [sdk-csharp/README.md](../../sdk-csharp/README.md)。

## 4. Go 轻量提供者

> 定位提醒：仅用于“少量简单方法、接入体量不想新建 Spring Boot 工程”的场景；不承载平台核心业务与 Spring 生态能力（i18n、断言、缓存、事务），数据库访问需自行解决。

### 4.1 最快跑通示例提供者

避免与主工程混用构建（Go 模块独立，不纳入根 POM/Jenkins；使用前确认本机 Go 环境符合 `go.mod` 要求）：

```powershell
cd dubbo-db-demo
go build -o dubbo-db-demo.exe .
$env:NACOS_ADDRESS = "127.0.0.1:8848"
.\dubbo-db-demo.exe
```

- 默认服务名 `go-user-provider`、端口 `20001`（`service.json` 的 `port`，可被 `DUBBO_PORT` 覆盖）；Nacos 地址可由 `NACOS_ADDRESS` 覆盖；
- 启动后 Nacos 上出现实例；打开 Dubbo Admin（本地 `http://127.0.0.1:9600`）查询示例契约 `org.apache.dubbo.samples.api.UserProvider`（以 `service.json` 实际声明为准），可查看方法签名并测试调用；
- Java 侧消费：无需 Java 接口 jar，经既有泛化调用链路按 `interface#group` 匹配消费；仅支持 `dubbo://`(TCP)+hessian2，不支持同名重载等限制详见 [Go 轻量提供者指南](../go-dubbo-provider-guide.md)。

### 4.2 自定义提供者要点

1. 在独立 Go module 中引用 `dubbo-go-starter`（可参考 `dubbo-db-demo` 的 `replace` 引用）；
2. 编写 `service.json`：声明 `application`、`port`、`nacosAddress`、`metadataGroup`、`services[].interface/version/group`、`methods[].name/parameterTypes/returnType`；
3. Go 实现结构体必须导出、以指针传入并提供 `Reference()`；方法名/参数类型/返回类型必须与 `service.json` 的擦除后 JVM 类型一致；
4. 启动时 `starter.Run(cfgPath, bindings...)` 按“加载校验 → 绑定表校验 → POJO 注册 → 装配 → 注册服务 → 发布元数据 → Serve”顺序执行；
5. 不引入 Triple/IDL，不整包导入 dubbo-go SPI（会误开 triple/reflection 并影响实例端口）；类型口径、配置字段和验收步骤严格按 [Go 轻量提供者指南](../go-dubbo-provider-guide.md)。

## 5. 第三方接入安全与验收

- **验收清单**：
  - [ ] 能登录并取得令牌；携带令牌可调用一个 `/private/**` 接口。
  - [ ] 能处理会话失效：Java/C# SDK 已注册会话失效回调；REST 客户端对 405/468 走重新登录流程。
  - [ ] 若接入推送/SSE：签票、建连、拉取消息链路可通，断线重连逻辑有上限与提示。
  - [ ] 若启用 Go 提供者：服务在 Nacos 可见、Dubbo Admin 可查询方法签名并测试调用。
- **安全要求**：
  - 生产环境使用 HTTPS、独立账号与密钥管理；不在客户端硬编码本地示例密码、不提交真实凭据；
  - 遵循最小权限原则，只授予需要的业务接口权限；不依赖隐藏按钮代替后端鉴权；
  - 生产关闭或保护 Knife4j 文档（`tbs.knife4j.enable=false`），管理端接口不裸露公网；
  - 第三方接入不需要也不应复制平台业务表或数据库凭据。

## 检查题

问题：第三方 Java 客户端收到 405/468 时，能否像 Web 管理后台一样自动刷新令牌？
答案：不能假定可以。官方 Java/C# SDK 不实现刷新令牌，405/468 统一按需要重新登录处理。
为什么：刷新令牌依赖 Web 端 HttpOnly Cookie，属于 Web 既有会话设计；SDK 通过会话失效回调/异常让宿主引导重新登录，避免在非浏览器环境误用刷新机制。

问题：有一个复杂订单计算服务，想把核心交易逻辑放进 Go 轻量提供者，是否合适？
答案：不合适。Go 轻量提供者只承载少量简单 RPC 方法，不承载平台核心业务与 Spring 生态能力，也没有 i18n、断言、缓存、事务等能力。
为什么：该套件的定位是“少量简单方法单二进制补充”，复杂业务应留在 Java 模块/主应用并按 [03 规范](../guideline/03-功能模块开发规范.md) 与 [07 清单](../guideline/07-Code-Review检查清单.md) 开发。
