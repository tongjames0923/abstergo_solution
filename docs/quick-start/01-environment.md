# 环境要求与数据库初始化

> 适用读者：准备在本地跑起项目基础链路的开发者。
> 前置：已安装 Docker 与 Docker Compose；能够访问本机端口；命令默认在仓库根目录执行。
> 读完能做到：启动全部本地依赖服务；创建 `core_app`、`nacos_config`、`xxl_job` 三个库并导入所需初始化脚本。
> 事实基线：`etc/docker/docker-compose.yml`、`app/src/main/resources/application*.yml`、`app-ui-vue/package.json`（最后核对：2026-12-26）。
> 范围边界：只覆盖本地开发/测试环境；生产中间件与安全配置见 [06 部署与运维规范](../guideline/06-部署与运维规范.md)。

## 1. 环境要求

| 组件 | 本地要求 | 说明/依据 |
|------|----------|-----------|
| JDK | 21 | 根 `pom.xml` 设置 `maven.compiler.release=21` |
| Maven | 3.6.3+ | 多模块 Maven 构建（根 `pom.xml`） |
| Docker / Docker Compose | Docker 20.10+（支持 `docker compose`） | 用于启动本地 MySQL/Nacos/Redis/RabbitMQ/MinIO/XXL-Job/Dubbo Admin |
| Node.js / npm | `package.json` 声明 `node >=8.9`、`npm >=3.0.0`；团队构建基线以 Node 16 为准（见 [06 规范](../guideline/06-部署与运维规范.md)） | Vue CLI 4 / webpack 4 工程；若使用 Node 17+ 遇到 OpenSSL 兼容错误，可设置 `NODE_OPTIONS=--openssl-legacy-provider`，实际以构建结果为准 |
| MySQL 客户端（可选） | 与 MySQL 8.x 兼容的 `mysql` 命令行 | 用于导入 `etc/sql_file/` 下脚本；也可用客户端工具执行 |

> 当前前端项目使用 npm（`package.json` 的 scripts 通过 `vue-cli-service` 运行），不要求 pnpm；不要照搬其他项目的 pnpm 命令。

## 2. 启动本地依赖服务

依赖编排文件：[etc/docker/docker-compose.yml](../../etc/docker/docker-compose.yml)。

```bash
cd etc/docker
docker compose up -d
cd ../..
```

| 服务 | 本地地址/端口 | 本地默认账号/凭据 | 用途 |
|------|---------------|-------------------|------|
| MySQL 8.4 | `127.0.0.1:3306` | `root / 123456` | 业务库、Nacos、XXL-Job 数据源 |
| Nacos v2.5.3（standalone） | `127.0.0.1:8848`（客户端另需 `9848`） | 以实际 Nacos 配置为准（本地未额外开启鉴权） | 注册中心 + 配置中心 |
| Redis 6.2 | `127.0.0.1:6379` | 密码 `123456` | 缓存、分布式锁、DataHolder、MQ 记录等 |
| RabbitMQ 4.3（management） | `127.0.0.1:5672`，控制台 `http://127.0.0.1:15672` | `admin / admin123` | MQ、事件广播、日志通道等 |
| MinIO | API `127.0.0.1:9000`，控制台 `127.0.0.1:9001` | `minioadmin / minioadmin` | 对象存储（OSS） |
| xxl-job-admin 2.5.0 | `http://127.0.0.1:9898/xxl-job-admin` | 控制台 `admin / 123456`；accessToken `123456789` | 定时/后台任务调度 |
| Dubbo Admin 0.6.0 | `http://127.0.0.1:9600` | 注册中心指向 Nacos | 查看 Dubbo 服务/元数据与测试调用 |

检查容器状态：

```bash
docker ps
```

> 以上账号密码是 Compose 的本地开发默认值；生产环境禁止沿用，改用独立凭据与密钥管理。

## 3. 初始化数据库

### 3.1 创建数据库

MySQL 容器未设置默认业务库，需要先创建三个库（`utf8mb4`）：

```bash
mysql -h127.0.0.1 -uroot -p123456 -e "CREATE DATABASE IF NOT EXISTS core_app DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE DATABASE IF NOT EXISTS nacos_config DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci; CREATE DATABASE IF NOT EXISTS xxl_job DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
```

- `core_app`：后端业务库。开发/本地环境下 `jkit.sql.auto.enabled` 默认 `true`、`mode: update`，应用启动时按实体注解自动补表/列/索引；`etc/sql_file/app_system.sql` 提供完整结构参考与初始数据。
- `nacos_config`：Nacos 配置持久化库，**必须**先导入脚本再启动或重启 Nacos 相关依赖。
- `xxl_job`：XXL-Job 调度中心库，使用定时任务/后台任务前必须初始化。

### 3.2 导入 Nacos 与 XXL-Job 初始化脚本

在仓库根目录执行（Git Bash/WSL/Linux shell）：

```bash
mysql -h127.0.0.1 -uroot -p123456 nacos_config < etc/sql_file/nacos_config.sql
mysql -h127.0.0.1 -uroot -p123456 xxl_job < etc/sql_file/xxl-job/xxl_job_init.sql
```

PowerShell 下不支持 `<` 重定向，可在 `mysql` 客户端中执行 `source`（路径替换为实际绝对路径），或通过 `cmd /c` 执行。

导入后建议重启一次 Nacos 容器，确保读取到初始化后的配置：

```bash
cd etc/docker
docker compose restart nacos
cd ../..
```

> 若不需要定时任务，可先不测 XXL-Job 调度链路，但主应用默认通过 Nacos 导入 `app-service.yml` 等配置（见 3.3），本地缺少 Nacos 时应用会回退本地 profile 启动。

### 3.3 理解主应用配置来源

[application.yml](../../app/src/main/resources/application.yml) 通过 `spring.config.import` 导入（均带 `optional:` 前缀）：

- Nacos 配置：`RABBITMQ.yml`、`CoreAppDb.yml`、`REDIS.yml`、`app-service.yml`（group `DEFAULT_GROUP`）；
- 本地 profile：`tbs`、`db`、`redis`、`mq`、`log`（对应 `application-{tbs,db,redis,mq,log}.yml`）；
- Nacos 地址：`NACOS_ADDRESS`，默认 `127.0.0.1:8848`。

本地默认数据源（[application-db.yml](../../app/src/main/resources/application-db.yml)）：

| 配置项 | 默认值 | 说明 |
|--------|--------|------|
| `DB_HOST` / `DB_PORT` | `127.0.0.1` / `3306` | MySQL 地址与端口 |
| `DB_NAME` | `core_app` | 业务库 |
| `DB_USERNAME` / `DB_PASSWORD` | `root` / `123456` | 与本地 Compose 默认值一致；如覆盖环境变量须与容器实际密码对齐 |
| `JKIT_SQL_AUTO_ENABLED` | `true` | 本地自动建表/更新结构；生产建议置 `false` 并用迁移脚本 |

## 4. 验收

- [ ] `docker ps` 能看到 MySQL、Nacos、Redis、RabbitMQ、MinIO、xxl-job-admin、Dubbo Admin 正常启动。
- [ ] MySQL 中存在 `core_app`、`nacos_config`、`xxl_job` 三个库。
- [ ] Nacos 库已导入 `nacos_config.sql`，且 `xxl_job` 库已导入 `xxl_job_init.sql`（使用调度时）。
- [ ] 本机可访问 `http://127.0.0.1:8848/nacos`、`http://127.0.0.1:15672`、`http://127.0.0.1:9001`。

下一步：[2-后端启动](./02-backend-start.md)。

## 检查题

问题：为什么只创建 `core_app` 库还不够？
答案：还应初始化 `nacos_config` 与（使用定时任务时）`xxl_job`，并导入对应初始化脚本。
为什么：主应用从 Nacos 读取配置与注册服务，XXL-Job 调度中心也依赖独立数据库；缺少初始化数据会导致配置导入/调度功能异常。

问题：本地 `DB_PASSWORD` 默认值与 Docker Compose 是否一致？
答案：一致，当前源码默认均为 `123456`；若用环境变量覆盖，需保证与 MySQL 实际密码一致。
为什么：`application-db.yml` 中 `${DB_PASSWORD:123456}` 是默认值；部分旧文档可能写过其他数字，排查时以当前源码与运行环境变量为准。
