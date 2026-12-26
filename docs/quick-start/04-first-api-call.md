# 首个 API 调用：登录、令牌与统一响应

> 适用读者：需要验证后端接口、联调前端或准备第三方接入的开发者。
> 前置：后端 `app` 已在 `http://127.0.0.1:8083` 启动，本地初始化数据可用。
> 读完能做到：用 curl 登录获取令牌、携带令牌访问私有接口、理解 `AjaxResult` 与常见错误码、知道 Knife4j 与接口分区。
> 事实基线：`publics/PublicLoginGrantController`、`privates/PrivateUserController`、`publics/PublicGatewayVersionController`、[04-接口设计与上线规范](../guideline/04-接口设计与上线规范.md)、`app/src/main/resources/application-tbs.yml`（最后核对：2026-12-26）。
> 范围边界：只演示基础认证与响应契约；具体业务接口以 [app/README.md](../../app/README.md)「REST API 清单」与 Knife4j 文档为准。

## 1. 接口分区与统一响应

| 前缀 | 认证要求 | 控制器位置 | 典型接口 |
|------|----------|------------|----------|
| `/public/**`（含 `/public/user/**`、`/public/gateway/**`） | 免认证 | `com.tbs.app.controller.publics` | 登录、登录授权列表、版本探针、公开升级检查等 |
| `/private/**` | 必须认证 | `com.tbs.app.controller.privates` | 用户/角色/字典/缓存/OSS/日志等管理与查询 |

所有接口统一返回 `AjaxResult`：

```json
{
  "code": 200,
  "message": "操作成功",
  "data": {}
}
```

- 成功码固定 `200`；`data` 为业务数据（对象/列表/分页 `PageVO{total,data}`）。
- 分页参数固定 `pageNum` / `pageSize`，放 query string。
- 错误提示 `message` 已按 i18n 处理，前端直接展示；第三方客户端按 `code` 做分支处理。

## 2. 登录获取令牌

统一登录端点为 `POST /public/user/login/{grantType}`；密码登录使用 `password`（旧的 `/public/user/login` 已标记废弃，不建议继续对接）。

```bash
curl -X POST http://127.0.0.1:8083/public/user/login/password \
  -H 'Content-Type: application/json' \
  -H 'Accept-Language: zh_CN' \
  -d '{"username":"admin","password":"123456"}'
```

- 本地初始化数据的默认管理员示例：`admin / 123456`；
- 请求头 `Accept-Language` 决定返回文案语言（如 `zh_CN` / `en_US`）；
- 成功响应 `data` 中包含 `token`、`tokenType`、`sessionId`、`expireTime` 等字段（以实际响应为准；`@class` 字段仅来自契约例外，HTTP 响应本身不启用全局类型信封）；
- Windows PowerShell 若 `curl` 被映射为 `Invoke-WebRequest`，请改用 `curl.exe` 执行同等命令。

其他登录授权类型可通过 `GET /public/user/login-grants` 查询当前启用的授权方式；企业微信、第三方应用等授权由后端适配器提供，第三方接入建议优先使用 Java/C# SDK 或后端文档确认字段。

## 3. 携带令牌调用私有接口

把上一步返回的令牌填入 `Authorization` 请求头（当前令牌为不透明串，本地示例不带 `Bearer` 前缀；头字段名以服务端配置为准，默认 `Authorization`）：

```bash
curl http://127.0.0.1:8083/private/user/info \
  -H 'Authorization: <token>'
```

- 预期返回 `code=200`，`data` 为当前登录用户信息；
- 也可以访问其他私有接口（如 `/private/user/query` 等，需有对应权限；具体路径/入参以 Knife4j 与控制器为准）；
- 未携带令牌/令牌无效/会话过期的行为：

| 业务码 | 含义 | 前端/客户端处理建议 |
|--------|------|---------------------|
| `200` | 成功 | 正常处理；`message` 含提示类型时按提示展示 |
| `401` | 未授权访问（未认证/令牌缺失等） | 引导登录/刷新会话流程 |
| `403` | 无权限 | 提示无权限，不要自动重试 |
| `405` | 会话失效/需要重新认证 | 前端 `request.js` 会尝试无感刷新并重放；失败则重新登录；第三方客户端/SDK 直接引导重新登录 |
| `468` | 刷新失败/需重新登录（Token 需刷新语义） | 前端直接走重新登录流程；SDK 抛/回调重登事件 |
| `500` | 系统异常 | 展示错误提示并排查服务端日志 |
| `601` / `701` | 调试信息 / 通知信息 | 前端分别走 console / Notification 展示 |

> 刷新令牌依赖 HttpOnly Cookie 属于 Web 端能力（统一登录的 `refresh` 授权类型）；第三方 Java/C# SDK 不实现刷新令牌，收到 405/468 时提示宿主重新登录。

## 4. 文档与版本探针

```bash
# 版本探针（蓝绿部署/兼容校验）
curl http://127.0.0.1:8083/public/gateway/version
```

- 接口文档（Knife4j）：`http://127.0.0.1:8083/doc.html`（由 `tbs.knife4j.enable` 控制，本地默认开启；生产建议关闭）；
- 版本探针返回 `version`、`versionCode`、视图路由版本 `viewVersion`/`viewVersionNo`、构建信息等，兼容判定以 `versionCode` 为准。

### 验收清单

- [ ] 登录接口返回 `code=200` 并取得令牌。
- [ ] 带 `Authorization` 头访问 `/private/user/info` 返回当前用户信息。
- [ ] 不带令牌访问私有接口返回未授权类业务码（根据实现可能为 405/401，按前端/客户端会话逻辑处理）。
- [ ] 能打开 `/doc.html` 或 `/public/gateway/version` 并看到预期响应。

下一步：[5-首个业务功能](./05-first-business-feature.md) 或 [6-第三方接入](./06-third-party-integration.md)。

## 检查题

问题：第三方客户端收到 `405`/`468` 时应自动刷新令牌吗？
答案：不应假定可以自动刷新；官方 Java/C# SDK 将这两类状态归为需要重新登录，Web 端才依赖 HttpOnly Cookie 做无感刷新。
为什么：刷新令牌机制属于 Web 会话设计，SDK 文档明确说明不实现刷新令牌；第三方宿主应监听会话失效回调并引导用户重新登录。

问题：新增一个业务错误码只改后端可以吗？
答案：不可以，需要同步后端 `AjaxResult` 定义、前端 `settings.js` 与 [04 分册错误码表](../guideline/04-接口设计与上线规范.md)。
为什么：前端统一在 `request.js` 按码表处理成功、刷新、重登与提示，漏同步会导致前后端行为不一致。
