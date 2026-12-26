# 前端启动（app-ui-vue）

> 适用读者：需要本地启动管理后台并与后端联调的开发者。
> 前置：后端已启动在 `http://127.0.0.1:8083`（见 [2-后端启动](./02-backend-start.md)），本地具备兼容版本的 Node.js 与 npm。
> 读完能做到：启动 `app-ui-vue` 开发服务器（默认 `:9528`），登录管理后台并确认接口经 `/api` 代理到后端；了解构建与部署入口。
> 事实基线：`app-ui-vue/package.json`、`app-ui-vue/vue.config.js`、`app-ui-vue/src/settings.js`、[app-ui-vue/README.md](../../app-ui-vue/README.md)（最后核对：2026-12-26）。
> 范围边界：只覆盖本地启动、代理与构建；生产 Nginx 细节见 [app-ui-vue/README.md](../../app-ui-vue/README.md) 与 [06 部署与运维规范](../guideline/06-部署与运维规范.md)。

## 1. 启动步骤

```bash
cd app-ui-vue
npm install
npm run dev
```

启动成功后访问 `http://localhost:9528`，默认进入登录页 `/login`。

- 开发端口默认 `9528`（[vue.config.js](../../app-ui-vue/vue.config.js) 读取 `port`/`npm_config_port`，可用 `port=9529 npm run dev` 覆盖；PowerShell 用 `$env:port=9529; npm run dev`）。
- 本工程**没有 Mock 服务**，登录、菜单、表单配置等都依赖真实后端。
- 默认本地管理员示例：`admin / 123456`（以初始化数据为准）。

## 2. 后端地址与 `/api` 代理

[vue.config.js](../../app-ui-vue/vue.config.js) 将 `/api` 代理到 [src/settings.js](../../app-ui-vue/src/settings.js) 的 `backend`（默认 `http://127.0.0.1:8083`），并做 `^/api` 前缀重写。

- 本地后端不是 `127.0.0.1:8083`（例如后端在其他机器或端口）时，修改 `src/settings.js` 的 `backend`；
- 页面与 `src/api/*` 中的请求统一走 `src/utils/request.js`，由它注入 `Authorization` 与 `Accept-Language`；
- `/api` 代理配置之外还包含 `/d/` 短链代理（下载码），修改代理时注意不要误伤 history 路由（详见 `vue.config.js` 注释）。

## 3. 常用命令

| 命令 | 作用 | 备注 |
|------|------|------|
| `npm run dev` | 启动开发服务器（端口 `9528`） | 需要后端 `app:8083` 可用 |
| `npm run build:prod` | 生产构建，输出到 `dist/` | 部署到 Nginx 静态目录 |
| `npm run build:stage` | 预发布构建（`--mode staging`） | 按环境使用 |
| `npm run lint` | ESLint 检查 `src` 下 `.js`/`.vue` | 提交前按团队要求执行（AI 不主动执行） |
| `npm run preview` | 本地预览构建产物 | 依赖已构建 `dist/` |

Node 兼容提示：`package.json` 声明 `node >=8.9`；按 [06 部署与运维规范](../guideline/06-部署与运维规范.md) 以 Node 16 作为构建基线。若使用 Node 17+ 遇到 Vue CLI 4 / webpack 4 的 OpenSSL 兼容报错，可在对应终端设置 `NODE_OPTIONS=--openssl-legacy-provider`（实际以本机构建结果为准）。

## 4. 登录与联调验收

1. 浏览器打开 `http://localhost:9528`，使用本地管理员示例 `admin / 123456` 登录（以实际初始化数据为准）。
2. 打开浏览器 DevTools → Network，确认登录及业务请求地址为 `/api/...`（由 dev server 代理到 `http://127.0.0.1:8083`）。
3. 登录后能进入首页，侧边菜单由动态路由生成；若菜单为空/按钮不可见，先核对后端菜单与权限配置（见 [7-常见问题排查](./07-troubleshooting.md)）。
4. 语言切换/国际化文案来自前端 `src/i18n` 与后端返回的 message，请求头 `Accept-Language` 由 `request.js` 统一注入。

### 验收清单

- [ ] `npm run dev` 启动成功并监听 `9528`。
- [ ] 登录页可打开，接口请求经 `/api` 到达后端 `8083`。
- [ ] 登录成功进入后台页面，菜单可加载。
- [ ] `npm run build:prod` 能产出 `dist/`（需要验证构建时由开发者本人执行）。

## 5. 构建与生产入口

- 生产构建：`npm run build:prod` → 输出 `app-ui-vue/dist/`。
- Nginx 参考配置：[app-ui-vue/nginx.conf](../../app-ui-vue/nginx.conf)（当前参考监听 `8866`，`/api/` 反代到后端，history 模式回落 `index.html`；配置示例中的 `proxy_pass` 指向 `127.0.0.1:8082`，部署时需按实际后端地址/端口调整，本地主应用默认为 `8083`）；部署前务必核对实际域名、后端地址与 TLS/安全策略。
- 生产构建禁止保留 `debugger`、Mock/开发环境地址；前端 `src/settings.js` 或构建环境中的 `backend` 需指向生产网关/后端地址。

下一步：[4-首个 API 调用](./04-first-api-call.md) 或 [5-首个业务功能](./05-first-business-feature.md)。

## 检查题

问题：前端请求直接配置成 `http://127.0.0.1:8083` 可以吗？开发环境默认走哪里？
答案：开发环境默认走 `/api`，由 `vue.config.js` 代理到 `src/settings.js` 的 `backend`（默认 `http://127.0.0.1:8083`）；不建议绕过代理在业务代码里拼接后端完整地址。
为什么：统一走 `request.js` 与代理可以确保令牌头、语言头、错误码处理和历史路由行为一致。

问题：只启动前端能登录吗？
答案：不能，项目无 Mock 服务，必须后端 `app` 及相关依赖服务运行。
为什么：登录、动态路由、表单配置、字典和业务数据都来自真实后端接口。
