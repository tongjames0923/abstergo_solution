# 后端启动

> 适用读者：需要本地启动主应用 `app` 或可选配套服务的开发者。
> 前置：已完成 [1-环境要求与数据库初始化](./01-environment.md)（依赖服务已启动、数据库已创建）。
> 读完能做到：构建并启动 `app` 主应用，访问版本探针与 Knife4j，调用登录接口拿到令牌；了解可选服务与关键配置。
> 事实基线：`app/src/main/java/com/tbs/app/AppApplication.java`、`app/src/main/resources/application*.yml`、[app/README.md](../../app/README.md)（最后核对：2026-12-26）。
> 范围边界：只覆盖本地启动与启动验收；生产构建/部署（Jenkins、Nginx、Nacos 发布）见 [06 部署与运维规范](../guideline/06-部署与运维规范.md)。

## 1. 构建并启动主应用

在仓库根目录执行：

```bash
# 打包主应用及其依赖模块
mvn clean package -pl app -am

# 运行可执行 jar（默认端口 8083）
java -jar app/target/app-1.0-SNAPSHOT.jar
```

也可以直接用 Maven 启动：

```bash
mvn spring-boot:run -pl app
```

启动日志中确认：

- 应用名 `app-service`、端口 `8083`；
- Dubbo 应用 `dubbo-app-system-service` 注册到 Nacos（`NACOS_ADDRESS`，默认 `127.0.0.1:8848`）；
- 若 Nacos 不可用，`spring.config.import` 为 `optional:`，应用可回退本地 profile 启动（但视图路由/远程配置等能力可能不完整）。

## 2. 常用环境变量与配置

主应用配置分层与全部环境变量见 [app/README.md](../../app/README.md)「配置体系」与 [application.yml](../../app/src/main/resources/application.yml)。本地常用项：

| 变量/配置 | 默认值 | 说明 |
|-----------|--------|------|
| `NACOS_ADDRESS` | `127.0.0.1:8848` | Nacos 注册/配置中心地址 |
| `DB_HOST` / `DB_PORT` / `DB_NAME` | `127.0.0.1` / `3306` / `core_app` | 业务库连接 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `123456` | 本地默认与 Compose 一致 |
| `REDIS_HOST` / `REDIS_PORT` / `REDIS_PASSWORD` | 见 [application-redis.yml](../../app/src/main/resources/application-redis.yml)（本地密码 `123456`） | Redis 连接 |
| `RABBITMQ_HOST` / `RABBITMQ_PORT` / `RABBITMQ_USERNAME` / `RABBITMQ_PASSWORD` | `127.0.0.1` / `5672` / `admin` / `admin123` | RabbitMQ 连接 |
| `OSS_ENABLE` / `OSS_TYPE` / `OSS_ENDPOINT` | `true` / `minio` / `http://127.0.0.1:9000` | 对象存储开关与地址（当前 [application-tbs.yml](../../app/src/main/resources/application-tbs.yml) 默认启用 MinIO） |
| `XXL_JOB_ADMIN_ADDRESS` / `XXL_JOB_ACCESS_TOKEN` | `http://127.0.0.1:9898/xxl-job-admin` / `123456789` | XXL-Job 调度中心 |
| `APP_GATEWAY_VERSION` / `APP_GATEWAY_VERSION_CODE` | 由 POM 注入（当前 `project.app.version` / `version-code`） | 版本探针返回与蓝绿兼容判定 |
| `JKIT_SQL_AUTO_ENABLED` | `true` | 本地自动建表/更新结构；生产建议 `false` |

> 配置以 `app/src/main/resources/application-*.yml` 与 Nacos 为准；生产环境请使用独立凭据与配置中心，不提交真实密钥。

## 3. 可选服务（按需启动）

主应用默认不强依赖以下独立服务；需要对应能力时再启动（命令在仓库根目录执行）：

```bash
# 数据字典服务（dic/dic-service，Dubbo 20779）
mvn clean package -pl dic/dic-service -am
java -jar dic/dic-service/target/*.jar

# 日志服务（logging/logging-impl；内含泛化 API 演示提供者 IStandaloneDemoService（group=demo，见 8-微服务转 HTTP 接口）与远程数据处理器 RemoteTableDataOperator（ITableDataHandler，见 9-多来源路由与数据处理器））
mvn clean package -pl logging/logging-impl -am
java -jar logging/logging-impl/target/*.jar

# CDC 服务（可选；需 SQL Server + Debezium，捕获变更并发布到 RabbitMQ）
mvn clean package -pl cdc-service -am
java -jar cdc-service/target/*.jar
```

Go 轻量提供者（`dubbo-db-demo`，默认 `:20001`）为独立 Go module，不纳入 Maven；启动方式与验收见 [6-第三方接入](./06-third-party-integration.md#4-go-轻量提供者)。

## 4. 启动验收

### 4.1 版本探针

```bash
curl http://127.0.0.1:8083/public/gateway/version
```

期望返回 `AjaxResult` 风格的 JSON，`data` 中包含 `version`、`versionCode`、`artifact`、`buildTime`、`instancePort` 等字段（字段以当前实现为准）。

### 4.2 API 文档

浏览器打开 `http://127.0.0.1:8083/doc.html`（Knife4j；由 `tbs.knife4j.enable` 控制，本地默认开启，生产建议关闭）。

### 4.3 登录冒烟

```bash
curl -X POST http://127.0.0.1:8083/public/user/login/password \
  -H 'Content-Type: application/json' \
  -d '{"username":"admin","password":"123456"}'
```

- 本地初始化数据中的默认管理员示例为 `admin / 123456`；
- 返回 `AjaxResult{code,message,data}`，`data` 中应包含 `token`、用户信息、令牌类型与过期时间等；后续请求携带 `Authorization: <token>`；
- 更多登录方式与响应细节见 [4-首个 API 调用](./04-first-api-call.md)。

### 4.4 验收清单

- [ ] 控制台日志显示主应用监听 `8083`，无启动 ERROR。
- [ ] `curl http://127.0.0.1:8083/public/gateway/version` 返回成功。
- [ ] `http://127.0.0.1:8083/doc.html` 可打开接口文档。
- [ ] 登录接口返回 `code=200` 与令牌；携带令牌访问 `/private/user/info` 成功。

## 5. 启动失败先看哪里

- 端口占用、数据库连接失败、Nacos 配置未导入、登录/权限异常等常见现象与排查顺序，见 [7-常见问题排查](./07-troubleshooting.md)。

下一步：[3-前端启动](./03-frontend-start.md) 或 [4-首个 API 调用](./04-first-api-call.md)。

## 检查题

问题：本地启动主应用前必须先保证 Nacos 可用吗？
答案：不绝对；Nacos 配置导入带 `optional:`，不可用时应用可回退本地 profile 启动，但依赖 Nacos 配置/注册的功能会受影响。
为什么：`application.yml` 中 `spring.config.import` 的 Nacos 项均为 `optional:nacos:...`，但服务注册、部分远程配置和视图路由依赖正常 Nacos。

问题：`DB_PASSWORD` 默认是多少？
答案：当前源码默认 `123456`，与本地 Compose 的 MySQL root 密码一致。
为什么：`app/src/main/resources/application-db.yml` 中配置为 `${DB_PASSWORD:123456}`；以源码和实际环境变量为准。
