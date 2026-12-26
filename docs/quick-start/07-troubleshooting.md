# 常见问题排查（启动、登录、接口与中间件）

> 适用读者：本地联调、启动排障或第三方接入过程中遇到问题的开发者。
> 前置：已按 [1-环境要求](./01-environment.md)～[3-前端启动](./03-frontend-start.md) 完成基本配置。
> 读完能做到：按现象快速定位启动、Nacos、数据库、前端代理、登录权限、MinIO、MQ/调度与 Go 提供者的常见问题，并知道去哪个权威文档深挖。
> 事实基线：当前仓库 `application*.yml`、`etc/docker/docker-compose.yml`、`app-ui-vue/vue.config.js`、[Java SDK README](../../sdk/README.md)、[docs/guideline/](../guideline/01-项目总览.md)（最后核对：2026-12-26）。
> 范围边界：覆盖本地常见现象，不替代日志、监控与生产运维手册；生产发布与检查以 [06 部署与运维规范](../guideline/06-部署与运维规范.md) 为准。

## 快速现象索引

| 现象 | 先去哪里 |
|------|----------|
| 启动日志报 Nacos 连接失败/配置未生效 | [1. Nacos 相关](#1-nacos-连接与配置问题) |
| 启动报数据库连接失败/表不存在 | [2. 数据库相关](#2-数据库连接与表结构问题) |
| 8083 端口占用、启动后接口 404/无法访问 | [3. 主应用启动与端口](#3-主应用启动与端口问题) |
| 前端 `npm run dev` 失败、Node/OpenSSL 报错 | [4. 前端启动与构建](#4-前端启动与构建问题) |
| 前端登录请求 404/跨域/未到后端 | [5. 前端代理与请求地址](#5-前端代理与请求地址问题) |
| 登录失败、接口 401/405/468、按钮/菜单不可见 | [6. 登录、令牌与权限](#6-登录令牌与权限问题) |
| 图片/文件上传或访问失败 | [7. MinIO/OSS 相关](#7-miniooss-相关问题) |
| RabbitMQ/XXL-Job/Go 提供者不可见 | [8. MQ、调度与 Go 提供者](#8-mq调度与-go-提供者问题) |

## 1. Nacos 连接与配置问题

**现象**：启动日志出现 Nacos 连接失败/配置导入警告；或修改配置后不生效。

**答案**：先核对 `NACOS_ADDRESS`、Nacos 容器状态与 `nacos_config` 库初始化。

**为什么**：主应用 `application.yml` 从 Nacos 导入 `RABBITMQ.yml`、`CoreAppDb.yml`、`REDIS.yml`、`app-service.yml`（均带 `optional:`，默认 `127.0.0.1:8848`）；Nacos standalone 依赖 MySQL 的 `nacos_config` 库，库未初始化或容器未正常启动时配置/注册能力会受影响。

**排查顺序**：

1. `docker ps` 确认 `abstergo_nacos` 处于运行状态，必要时 `docker logs abstergo_nacos` 查看初始化错误；
2. 核对 `etc/sql_file/nacos_config.sql` 是否已导入 `nacos_config` 库，导入后重启 Nacos 与相关服务；
3. 在 Nacos 控制台确认存在 `app-service.yml`、`CoreAppDb.yml`、`RABBITMQ.yml`、`REDIS.yml` 等配置，或确认应用已按本地 profile 回退启动；
4. 本机/跨机访问时核对防火墙端口：Nacos 2.x 客户端除 `8848` 外还需要 `9848`（集群/额外端口按实际环境放开）；
5. 修改 Nacos 配置后确认应用已刷新或重启。

> 本地 Nacos 无法启动时，应用仍可按本地 `application-{tbs,db,redis,mq,log}.yml` 启动（`optional:` 导入），但视图路由、部分远程配置与注册发现可能不可用；不要把“能启动”当作“配置链路正常”。

## 2. 数据库连接与表结构问题

**现象**：启动报 `Access denied for user 'root'@...`、`Unknown database 'core_app'`、找不到表/索引异常，或登录查不到默认管理员。

**答案**：核对数据库是否创建、账号密码是否与 Compose/环境变量一致，以及 `jkit.sql.auto` 是否成功执行。

**为什么**：`application-db.yml` 默认连接 `jdbc:mysql://${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME:core_app}`，账号 `root`、密码 `${DB_PASSWORD:123456}`；开发环境依赖 `jkit.sql.auto`（`enabled: true`、`mode: update`）按实体扫描包自动建表/补列/索引；初始化数据则来自/参考 `etc/sql_file/app_system.sql`。

**排查顺序**：

1. 执行 `mysql -h127.0.0.1 -uroot -p123456 -e "SHOW DATABASES;"`，确认 `core_app` 存在；不存在则按 [01-environment](./01-environment.md) 创建；
2. 检查是否设置过 `DB_PASSWORD`/`DB_NAME` 等环境变量或 IDE 启动参数，与 MySQL 实际密码/库名对齐（本地 Compose 密码 `123456`）；
3. 启动日志查看 `jkit.sql.auto` 是否因 `fail-fast: true` 中断；核对实体扫描包配置（见 `application-db.yml`）与报错表名；
4. 表结构与初始化数据核对：查看 `etc/sql_file/app_system.sql`（含结构与初始数据参考）；不要手写未被实体注解声明的 DDL 索引绕过 `@Table`；
5. 若使用生产或共享库，确认 `JKIT_SQL_AUTO_ENABLED` 已关闭并使用正式迁移脚本（见 [06 规范](../guideline/06-部署与运维规范.md)）。

## 3. 主应用启动与端口问题

**现象**：`Port 8083 was already in use`、启动后 `/doc.html` 或接口无法访问、403/404。

**答案**：确认进程是否已占用 8083、应用是否以正确配置启动、请求是否带了正确的路径前缀。

**为什么**：`server.port: 8083`；接口前缀为 `/public/**` 与 `/private/**`（无 context-path）；未授权或路径不存在会返回对应业务码/错误页。

**排查顺序**：

1. 检查 8083 占用（Windows `netstat -ano | findstr :8083` / Linux `lsof -i:8083`），停掉冲突进程或谨慎调整端口；
2. 查看启动日志是否有数据库、端口、依赖装配错误；
3. 用 `curl http://127.0.0.1:8083/public/gateway/version` 确认应用已监听；
4. 核对请求 URL 是否包含正确分区前缀（`/public/user/login/password`、`/private/user/info`）与 HTTP 方法；
5. 确认 `/doc.html` 是否被关闭（`tbs.knife4j.enable`）或权限白名单配置被改动。

## 4. 前端启动与构建问题

**现象**：`npm install` / `npm run dev` 失败；`ERR_OSSL_EVP_UNSUPPORTED` 或 webpack 兼容报错；构建缓慢/失败。

**答案**：使用符合工程要求的 Node/npm 版本；Node 17+ 可尝试设置 `NODE_OPTIONS=--openssl-legacy-provider`（视环境）。

**为什么**：前端为 Vue CLI 4 / webpack 4 工程，`package.json` 声明 `node >=8.9`，[06 部署与运维规范](../guideline/06-部署与运维规范.md) 以 Node 16 作为构建基线；高版本 Node 的 OpenSSL 策略可能与旧构建链不兼容；工程未使用 pnpm。

**排查顺序**：

1. `node -v`、`npm -v` 核对环境；推荐使用与团队一致的 Node 16 环境；
2. 若在 Node 17+ 遇到 OpenSSL 错误，先设置 `NODE_OPTIONS=--openssl-legacy-provider` 重试（Windows PowerShell：`$env:NODE_OPTIONS="--openssl-legacy-provider"; npm run dev`）；
3. 清理并重装依赖（`node_modules`）后再试；
4. 启动前确保后端 `app:8083` 已运行（前端无 Mock）；
5. 如 `npm run lint` 失败，按 [05 前端规范](../guideline/05-前端开发规范.md) 修复后再提交。

## 5. 前端代理与请求地址问题

**现象**：登录请求浏览器控制台报 404、CORS、`ERR_CONNECTION_REFUSED`，或请求发到了错误端口。

**答案**：确认开发代理 `/api` 的 `backend` 指向正确后端地址，且后端已启动。

**为什么**：`vue.config.js` 将 `/api` 代理到 `src/settings.js` 中的 `backend`（默认 `http://127.0.0.1:8083`）并重写 `/api` 前缀；业务代码经 `src/utils/request.js` 统一发请求。

**排查顺序**：

1. DevTools → Network 查看请求 URL 是否为 `/api/...` 且由 `localhost:9528` 发出；
2. 核对 `app-ui-vue/src/settings.js` 的 `backend` 与后端实际地址/端口；
3. 确认后端 `8083` 可访问（先 `curl` 版本探针）；
4. 不要绕过 `request.js` 另建 axios 或把后端地址硬编码到业务代码；
5. 生产环境由 Nginx 代理 `/api` 时，核对 [app-ui-vue/nginx.conf](../../app-ui-vue/nginx.conf) 的 `rewrite`/`proxy_pass` 与后端地址。

## 6. 登录、令牌与权限问题

**现象**：登录提示失败；调用私有接口返回 401/403/405/468；登录成功但菜单为空、按钮不可见。

**答案**：按“账号数据 → 令牌/会话 → 权限/菜单 → 按钮/接口映射”顺序定位。

**为什么**：统一登录取令牌；`/private/**` 需 `Authorization` 认证并校验权限；前端 `request.js` 对 405/401 触发刷新/重登流程、对 468 直接引导重登；菜单/按钮由后端下发的路由与权限编码决定，按钮显示与接口放行是两件事（后端还需 `menu`/API 权限与 `uri+method` 匹配）。

**排查顺序**：

1. **登录失败**：确认 `core_app` 中存在初始化管理员数据（本地示例 `admin / 123456`，参考 `etc/sql_file/app_system.sql`），账号未被禁用；确认 auth 相关配置与数据库一致；查看后端登录接口响应 `code/message`；
2. **接口 401/403**：确认请求头带 `Authorization`（默认裸 token，不加 `Bearer`），接口是否属于 `/private/**`；403 检查角色/权限点是否授权；
3. **405/468**：按会话逻辑处理——前端会尝试无感刷新后重登；第三方 SDK/客户端直接重新登录（SDK 已封装失效回调）；本地联调检查系统时间与令牌过期设置；
4. **菜单不显示**：确认登录用户非管理员时角色是否授权对应菜单；检查动态路由接口返回与前端缓存（可尝试重新登录/清缓存）；
5. **按钮不显示/显示但接口失败**：核对前端按钮权限编码、后端权限点登记及 `menu` 的 `uri`+`method` 是否与真实请求一致；给角色补齐权限后重新登录验证。

## 7. MinIO/OSS 相关问题

**现象**：上传失败、上传成功但访问图片 404/无法预览。

**答案**：核对 OSS 开关、MinIO 端点/凭据、桶是否存在与桶策略，以及前后端使用的资源地址。

**为什么**：当前 `application-tbs.yml` 中 `tbs.oss.enable=${OSS_ENABLE:true}`、`type=minio`、`endpoint=http://127.0.0.1:9000`、默认桶 `app-files`（可用 `OSS_DEFAULT_BUCKET` 覆盖）、MinIO 凭据默认 `minioadmin/minioadmin`；上传与访问依赖 MinIO 服务、桶存在和访问路径正确。

**排查顺序**：

1. `docker ps` 确认 MinIO 容器运行；打开控制台 `http://127.0.0.1:9001` 确认桶（默认 `app-files` 或你配置的桶）存在；
2. 核对 `OSS_ENABLE`、`OSS_TYPE`、`OSS_ENDPOINT`、`OSS_ACCESS_KEY_ID`、`OSS_ACCESS_KEY_SECRET` 与 `OSS_DEFAULT_BUCKET`；
3. 浏览器 Network 查看返回的文件 URL/下载码路径是否正确，是否被前端/代理改写；
4. 核对桶访问策略（公开读/预签名 URL）与生产资源域名配置；模块细节见 [oss/README.md](../../oss/README.md)。

## 8. MQ、调度与 Go 提供者问题

**现象**：MQ 消息投递/消费异常；XXL-Job 调度不触发；Go 提供者在 Dubbo Admin 不可见或调用失败。

**答案**：核对容器状态、库初始化、连接配置与服务注册元数据；Go 提供者重点看 Nacos、协议/端口与 `service.json` 契约一致性。

**为什么**：RabbitMQ 由 `etc/docker/docker-compose.yml` 提供（本地 `admin/admin123`），业务经 MQ v2 契约发送；XXL-Job 依赖 `xxl_job` 库与 `XXL_JOB_ADMIN_ADDRESS`/`XXL_JOB_ACCESS_TOKEN`；Go 提供者通过 Nacos 注册并按标准 Dubbo 元数据发布 `ServiceDefinition`，必须仅 `dubbo://`(TCP)+hessian2 且契约类型与 Go 实现一致。

**排查顺序**：

1. **MQ**：检查 `docker ps` RabbitMQ 容器、`RABBITMQ_*` 配置、连接/队列日志；按 [mq-v2 设计概要](../mq-v2-design-outline.md) 与 [mq-mod/README.md](../../mq-mod/README.md) 核对消息头（`payloadType`/`payloadFormat`）和监听上下文；
2. **XXL-Job**：确认 `xxl_job_init.sql` 已导入 `xxl_job` 库、调度中心 `http://127.0.0.1:9898/xxl-job-admin` 可登录、accessToken 一致、执行器已注册且对应任务已配置触发；
3. **Go 提供者**：确认 `NACOS_ADDRESS` 指向同一 Nacos、`DUBBO_PORT` 未被占用、`service.json` 与二进制同目录、服务实例在 Nacos 可见；查看启动日志是否因契约校验/POJO 注册失败；
4. **Dubbo Admin 不可见/调用失败**：核对 `http://127.0.0.1:9600`、`services[].interface/group` 与消费端 `interface#group` 匹配（不支持同名重载），类型串为擦除后 JVM 类型；不要引入 Triple/IDL 或整包 SPI 导入（详见 [go-dubbo-provider-guide.md](../go-dubbo-provider-guide.md)）。

## 9. 排查完仍无法定位时

1. 保留最小复现：现象、环境变量（脱敏）、关键日志、容器 `docker ps`/`docker logs` 输出、请求与响应；
2. 对照 [架构与开发规范说明](../architecture-and-development-guide.md) 的“事实来源优先级”核对配置；
3. 涉及模块细节时阅读对应模块 `README.md`，涉及规范边界时以 [docs/guideline/](../guideline/01-项目总览.md) 与 [07 检查清单](../guideline/07-Code-Review检查清单.md) 为准；不要把其他项目的端口、账号或命令直接套用。

## 检查题

问题：`application.yml` 的 Nacos 导入带 `optional:`，是否意味着可以完全忽略 Nacos 初始化？
答案：不能。本地可以回退启动，但 Nacos 库未初始化/服务不可用时，配置中心导入、服务注册与部分功能会受影响；要跑完整链路仍需正确初始化 Nacos。
为什么：`optional:` 只表示导入失败不阻断启动，不代表相关功能可用。

问题：图片上传成功但页面访问 404，一定是后端上传接口坏了吗？
答案：不一定。还需检查 MinIO 桶是否存在、访问策略、返回 URL 与前端/生产资源域名配置。
为什么：上传写对象与通过 HTTP 访问对象是两个环节，桶策略/地址/代理任一环节错误都会导致图片无法显示。
