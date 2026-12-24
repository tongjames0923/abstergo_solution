# Etc 模块 - 系统配置与部署资源

## 模块概述

Etc模块是Abstergo解决方案的配置和部署资源目录，包含Docker容器化部署配置、数据库初始化脚本以及系统表单配置等关键资源文件。该模块为整个系统的部署和运维提供基础设施支持。

## 目录结构

```
etc/
├── docker/                          # Docker容器化部署配置
│   └── docker-compose.yml          # Docker Compose编排文件
└── sql_file/                       # 数据库初始化与增量升级脚本
    ├── app_system.sql              # 应用系统数据库初始化（含初始化数据）
    ├── app_system_struct.sql       # 应用系统表结构快照
    ├── nacos_config.sql            # Nacos 配置中心数据库初始化
    ├── mq_record.sql               # MQ v2 记录三表（含 DROP TABLE，存量库勿直接全量执行）
    ├── upgrade_view_route_backend_compat.sql  # 视图路由新增 min_backend_version
    ├── upgrade_sys_file.sql        # 文件台账表 sys_file
    ├── upgrade_push_message_index.sql # 推送消息索引补充
    ├── sys_event_subscription.sql / sys_event_action.sql / sys_condition_rule.sql
    ├── sys_user_external_identity.sql # 外部身份绑定表
    ├── upgrade_sys_generic_api.sql / demo_generic_api.sql / route_generic_api_config.sql
    ├── cdc_user_init.sql
    ├── form-config/                # 表单配置相关SQL（历史）
    └── xxl-job/                    # XXL-Job任务调度SQL（历史）
```

## 核心功能

### 1. Docker容器化部署

#### Docker Compose配置 (docker-compose.yml)
提供完整的微服务基础设施容器化部署方案：

**支持的服务容器：**
- **MySQL数据库** (abstergo_mysql)
  - 端口: 3306
  - 根密码: 123456
  - 字符集: utf8mb4
  - 自动重启策略

- **Zookeeper注册中心** (abstergo_zookeeper)
  - 客户端端口: 2181
  - 集群通信端口: 2888, 3888
  - 管理界面端口: 8989
  - 自动重启策略

- **Redis缓存服务** (abstergo_redis)
  - 端口: 6379
  - 认证密码: 123456
  - 自动重启策略

- **RabbitMQ消息队列** (abstergo_rabbitmq)
  - 服务端口: 5672
  - 管理界面: 15672
  - 默认用户: admin/admin123
  - 自动重启策略

- **XXL-Job任务调度中心** (xxl_job_admin)
  - 访问端口: 9898
  - 支持MySQL数据库连接
  - 访问令牌: 123456789
  - 自动重启策略

- **Dubbo管理控制台** (abstergo_dubbo_admin)
  - 访问端口: 9600
  - 集成Zookeeper注册中心
  - 自动重启策略

### 2. 数据库初始化脚本

#### 应用系统数据库 (app_system.sql)
完整的应用系统数据库初始化脚本，包含：
- 动态表单配置表
- 表单字段配置表
- 表单字段关系表
- 属性关系表
- 属性值配置表
- 用户管理相关表
- 公司管理相关表

#### Nacos配置中心数据库 (nacos_config.sql)
Nacos配置中心数据库初始化脚本，包含：
- 配置信息表
- 配置聚合表
- 配置Beta表
- 配置标签表
- 集群容量信息表
- 历史配置信息表
- 租户容量信息表

#### XXL-Job任务调度初始化 (xxl_job_init.sql)
完整的XXL-Job分布式任务调度系统数据库初始化脚本：

**核心表结构：**
- **xxl_job_user** - 用户管理表
- **xxl_job_info** - 任务信息表
- **xxl_job_log** - 任务执行日志表
- **xxl_job_group** - 执行器分组表
- **xxl_job_registry** - 执行器注册表
- **xxl_job_lock** - 分布式锁表

**预置任务配置：**
- 通用JSON运行任务接口
- JSON任务帮助接口
- 异步任务支持列表
- 异步任务调用接口

#### 表单配置初始化 (form-configv1.sql)
系统表单配置表结构和预置数据：

**核心功能：**
- **property_value表** - 属性值配置表
- 支持多种表单控件属性配置
- 包含输入框、选择器、日期选择器等控件配置
- 支持国际化占位符文本

**配置特性：**
- 支持JSON属性值转换器
- 包含Element UI组件属性配置
- 预置用户管理、公司管理等表单配置

## 快速部署

### 环境要求
- Docker 20.10+
- Docker Compose 2.0+
- MySQL 5.7+

### 部署步骤

1. **启动基础设施服务**
   ```bash
   cd etc/docker
   docker-compose up -d
   ```

2. **初始化数据库**
   ```bash
   # 执行应用系统数据库初始化
   mysql -h localhost -P 3306 -u root -p < sql_file/app_system.sql

   # 执行 Nacos 配置中心数据库初始化
   mysql -h localhost -P 3306 -u root -p < sql_file/nacos_config.sql

   # 存量 v1.7 升级到 v1.8 的增量脚本（按需执行）
   mysql -h localhost -P 3306 -u root -p core_app < sql_file/upgrade_view_route_backend_compat.sql
   mysql -h localhost -P 3306 -u root -p core_app < sql_file/upgrade_sys_file.sql
   mysql -h localhost -P 3306 -u root -p core_app < sql_file/upgrade_push_message_index.sql
   # 启用 mq-db 时建 MQ 记录三表（mq_record.sql 含 DROP TABLE IF EXISTS，存量库请勿直接全量执行，仅取建表段）
   mysql -h localhost -P 3306 -u root -p core_app < sql_file/mq_record.sql
   ```

   > 存量库索引差异提示：`oss_download_code.uk_code` 与 `sys_token.uk_token` 在实体中已改为普通索引/无唯一约束，升级时请按业务需要评估并调整为普通索引；`etc/sql_file/app_system.sql` 与 `app_system_struct.sql` 为基线快照，尚未包含该变更。

3. **验证服务状态**
   - MySQL: `mysql -h localhost -P 3306 -u root -p`
   - Redis: `redis-cli -h localhost -p 6379 -a 123456 ping`
   - RabbitMQ: 访问 http://localhost:15672 (admin/admin123)
   - Zookeeper: 访问 http://localhost:8989
   - Dubbo Admin: 访问 http://localhost:9600
   - XXL-Job: 访问 http://localhost:9898

## 配置说明

### Docker服务配置

#### MySQL配置
```yaml
mysql:
  image: docker.m.daocloud.io/library/mysql:8.4
  ports: ["3306:3306"]
  environment:
    MYSQL_ROOT_PASSWORD: 123456
    TZ: Asia/Shanghai
  command: --character-set-server=utf8mb4 --collation-server=utf8mb4_unicode_ci
```

#### Zookeeper配置
```yaml
zookeeper:
  image: docker.1ms.run/library/zookeeper:3.9.5
  ports: ["2181:2181", "2888:2888", "3888:3888", "8989:8080"]
```

#### Redis配置
```yaml
redis:
  image: docker.m.daocloud.io/library/redis:6.2.19
  ports: ["6379:6379"]
  command: redis-server --requirepass 123456
```

#### RabbitMQ配置
```yaml
rabbitmq:
  image: docker.1ms.run/library/rabbitmq:3.10-management
  ports: ["5672:5672", "15672:15672"]
  environment:
    RABBITMQ_DEFAULT_USER: admin
    RABBITMQ_DEFAULT_PASS: admin123
```

#### XXL-Job配置
```yaml
xxl-job-admin:
  image: docker.1ms.run/xuxueli/xxl-job-admin:2.5.0
  environment:
    PARAMS: '--xxl.job.accessToken=123456789 --spring.datasource.url=jdbc:mysql://mysql:3306/xxl_job?useUnicode=true&characterEncoding=UTF-8&autoReconnect=true&serverTimezone=Asia/Shanghai --spring.datasource.username=root --spring.datasource.password=123456'
  ports: ["9898:8080"]
```

#### Dubbo Admin配置
```yaml
dubbo-admin:
  image: docker.1ms.run/apache/dubbo-admin:0.6.0
  ports: ["9600:38080"]
  environment:
    - admin.registry.address=zookeeper://zookeeper:2181
    - admin.config-center=zookeeper://zookeeper:2181
    - admin.metadata-report.address=zookeeper://zookeeper:2181
    - server.port= 38080
```

### 数据库配置

#### 应用系统数据库
- 数据库: app_system
- 字符集: utf8mb4
- 支持中文存储

#### XXL-Job数据库
- 数据库: xxl_job
- 用户名: root
- 密码: 123456
- 字符集: UTF-8
- 时区: Asia/Shanghai

## 安全配置

### 服务认证
- **MySQL**: 密码认证 (123456)
- **Redis**: 密码认证 (123456)
- **RabbitMQ**: 用户名密码认证 (admin/admin123)
- **XXL-Job**: 访问令牌认证 (123456789)

### 网络隔离
- 容器间网络通信
- 端口映射到宿主机
- 支持内网访问控制

## 监控与运维

### 服务监控
- **MySQL**: 内置监控命令
- **Redis**: 内置监控命令
- **RabbitMQ**: Web管理界面监控
- **Zookeeper**: Web控制台监控
- **XXL-Job**: 任务执行监控面板

### 日志管理
- 容器日志: `docker-compose logs [service]`
- 服务日志: 各服务内置日志系统
- 任务日志: XXL-Job执行日志记录

## 故障排查

### 常见问题

1. **容器启动失败**
   ```bash
   # 查看容器状态
   docker-compose ps
   
   # 查看容器日志
   docker-compose logs [service-name]
   ```

2. **数据库连接失败**
   - 检查MySQL服务状态
   - 验证数据库连接信息
   - 检查网络连通性

3. **服务无法访问**
   - 检查端口映射配置
   - 验证防火墙设置
   - 检查服务健康状态

### 性能优化

#### Redis优化
- 配置合理的内存策略
- 设置适当的过期时间
- 启用持久化配置

#### RabbitMQ优化
- 配置消息持久化
- 设置合理的队列长度
- 优化消费者配置

## 版本信息

### 当前版本
- **Docker Compose**: 3.8
- **MySQL**: 8.4
- **Zookeeper**: 3.9.5
- **Redis**: 6.2.19
- **RabbitMQ**: 3.10-management
- **XXL-Job**: 2.5.0
- **Dubbo Admin**: 0.6.0

### 更新日志
- v1.0.0: 初始版本，包含基础服务容器化配置
- v1.1.0: 新增XXL-Job任务调度支持
- v1.2.0: 完善表单配置和数据库初始化脚本
- v1.8.0: 新增 MQ v2 记录三表、视图路由最低兼容后端版本、文件台账 `sys_file`、推送消息索引等增量脚本，同步 SQL 脚本清单
- v1.3.0: 新增MySQL和Zookeeper服务支持

## 许可证

本项目采用 Apache License 2.0 许可证，详情请参阅 [LICENSE](../LICENSE) 文件。

---

**最后更新**: 2026年12月  
**版本**: 1.8.0
