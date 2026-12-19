# sql-routing-impl - 多数据源路由功能包

`sql-routing-impl` 是 SQL 模块的独立多数据源功能包，基于基座 `sql-api` / `sql-impl` 已经提供的：

- 实体元数据数据源标识解析（`@Table.catalog` / `@SelectSQL.dataSourceId`）
- 多方言并存与按数据源标识选择方言/组装器
- 单 `SqlSessionFactory` + MyBatis 执行链路
- DataSource 装饰与 JDBC 执行拦截/观测

在不引入 `@DS` 注解、不新增第二个 `SqlSessionFactory` 的前提下，把容器里 Spring Boot 自动装配的默认主库保留为唯一 `DataSource` Bean，并将副库连接池纳入同一路由入口，实现**实体固定绑定数据源**的读写、方言、事务与观测统一。

> 基座能力的详细说明（数据源标识解析与 `SqlSourceContext`、多方言 Provider/Registry/Resolver、单 `SqlSessionFactory` 执行链路、DataSource 装饰与 JDBC 拦截）见上级文档 [sql/README.md](../README.md) 的「基座能力说明（sql-api / sql-impl）」及「六、DataSource 装饰与 JDBC 执行拦截」章节；本模块文档只描述路由功能包自身的实现与使用方式。

## 目录

- [一、模块定位与能力边界](#一模块定位与能力边界)
- [二、依赖与接入](#二依赖与接入)
- [三、整体设计](#三整体设计)
- [四、配置说明](#四配置说明)
- [五、使用指南](#五使用指南)
- [六、多线程与异步](#六多线程与异步)
- [七、注意事项与限制](#七注意事项与限制)
- [八、国际化错误与日志排查](#八国际化错误与日志排查)

---

## 一、模块定位与能力边界

### 1. 能做什么

- 保留 Spring Boot `spring.datasource` 作为默认主库，不替换其连接池，不触发 `DataSourceAutoConfiguration` 退避；
- 支持通过**配置属性**或**注册描述 Bean**导入任意数量的副数据源连接池；
- 实体通过 `@Table(catalog = "<sourceId>")` 或 `@SelectSQL(dataSourceId = "<sourceId>")` 绑定逻辑数据源；
- Mapper、`GenericMapper` CRUD 方法、MyBatis default 方法、DSL 流式查询、`queryByQO`、`FetchMapper`、`BatchUpdateExecutor` 统一按实体数据源标识路由连接和方言；
- 多方言模块可同时存在，按数据源标识解析对应 `SqlDialect` 与 `ISqlAssembler`；
- 启动期强校验默认数据源包装链与所有注册源的方言映射；
- 单事务内绑定首次物化的数据源，阻止同一事务跨源切换；
- 支持跨线程执行实体 DSL 时按构建期捕获的数据源标识路由。

### 2. 不做什么

- **不注册副库 `DataSource` Bean**：副库连接池由 `RoutingDataSourceRegistry` 创建、持有并在容器关闭时统一销毁；
- **不提供 `@DS` 等业务切换注解**：一个实体类固定属于一个逻辑数据源；
- **不支持跨数据源事务与跨源 JOIN**：同一事务只能使用一个物理数据源，跨源操作必须拆分；
- **不提供副库 jkit 自动建表**：为避免误建表/结构冲突风险，副库表结构由迁移脚本维护；主库 jkit 自动建表沿用 `jkit.sql.auto.*` 配置，经路由数据源默认落主库；
- **不动态增删数据源**：源注册发生在启动期，运行期不支持热增删路由源；
- **不改变 `TbsDataSourceDecorator` 的职责**：装饰器仍只做 JDBC 执行拦截与观测，不承担数据源选择。

---

## 二、依赖与接入

### 1. Maven 依赖

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>sql-routing-impl</artifactId>
</dependency>
```

同时需要：

- 基础 SQL 模块：`sql-impl`（由本模块传递依赖）；
- 至少一个方言实现模块，例如 `sql-mysql-impl`（同时携带 JDBC 驱动）；
- 副库为其他数据库时，还需引入对应方言模块与 JDBC 驱动；使用自定义连接池时由使用方自行准备驱动依赖。

### 2. 自动配置

模块通过 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册：

```text
com.tbs.sql.routing.autoconfig.SqlRoutingAutoConfiguration
```

生效条件：

```yaml
tbs:
  sql:
    routing:
      enable: true
```

默认 `false`，关闭时路由模块不注册任何 Bean，SQL 模块保持原有单数据源行为。

### 3. 基本前提

- 必须启用 Spring Boot 数据源自动配置（`spring.datasource.*`），容器中默认主库 Bean **名称必须为 `dataSource`**；
- 容器中只能存在一个 `DataSource` Bean；副库必须通过本模块的配置或 `RoutingDataSourceRegistration` 注册，不能自己声明 `@Bean DataSource`；
- MyBatis 仍使用容器唯一的 `SqlSessionFactory`，不需要配置多数据源 Mapper 扫描或 `sqlSessionFactoryRef`。

推荐排查日志配置：

```yaml
logging:
  level:
    com.tbs.sql: debug
```

---

## 三、整体设计

### 1. 包装链与 Bean 关系

最终 `dataSource` 单例的包装链（装饰器开启时）为：

```text
TbsDataSourceDecorator                  外层：连接准入/执行拦截/SQL 观测
        └── LazyConnectionDataSourceProxy   延迟物化物理连接，避免事务开启阶段过早取连接
                └── RoutingDataSource          按 SqlSourceContext 选择目标数据源
                        ├── default        -> Spring Boot 自动装配的主库 HikariDataSource
                        └── <sourceId>     -> RoutingDataSourceRegistry 管理的副库连接池
```

关闭 `tbs.sql.enable-datasource-intercept` 时，最终 Bean 为 `LazyConnectionDataSourceProxy(RoutingDataSource(primary))`，不含外层装饰器。

关键设计点：

1. **路由通过 BeanPostProcessor 包装已有单例，而不是新增 BeanDefinition**  
   `RoutingDataSourceBeanPostProcessor` 以 `PriorityOrdered`（`Ordered.HIGHEST_PRECEDENCE`）只处理 Bean 名为 `dataSource` 的 `DataSource` 实例，返回 `LazyConnectionDataSourceProxy`，不修改原 Bean 定义的类型和名称。这样 Spring Boot 依然认为容器里只有唯一的 `dataSource`，MyBatis、事务管理器、jkit、健康检查都自动使用最终包装后的数据源。

2. **延迟连接代理解决“事务先于 Mapper 路由”问题**  
   Spring `DataSourceTransactionManager.doBegin` 在事务开启阶段就会调用 `getConnection()`、`getAutoCommit()`。若直接使用 `RoutingDataSource`，此时 Mapper 路由上下文尚未绑定，会错误物化到默认主库。  
   `RoutingDataSourceBeanPostProcessor` 在构造延迟代理后**显式调用 `lazyProxy.setDefaultAutoCommit(true)`**，固定“事务开启阶段 `getAutoCommit()` 直接返回而不触发物理连接获取”的前提，不依赖 Spring 版本的默认值，避免后续升级或有人修改代理配置导致连接静默提前物化、路由失效。随后进入 Mapper 包装器绑定 `sourceId`，第一次真正执行 SQL（`prepareStatement` / `createStatement` 等）时才向 `RoutingDataSource` 获取对应物理连接。

3. **外层装饰器负责拦截观测**  
   `RoutingDataSourceBeanPostProcessor` 优先级高于 `DataSourceDecorationPostProcessor`，所以最终包装顺序一定是“装饰器最外层”。原来装饰器里的路由 resolver 钩子已移除，装饰器只保留连接/执行拦截与 SQL 观测。

4. **副库连接池与主库生命周期独立**  
   `RoutingDataSourceRegistry` 按配置顺序先注册 `tbs.sql.routing.sources.*`，再注册容器中的 `RoutingDataSourceRegistration` Bean。副库池默认用 HikariCP 创建（`new HikariDataSource(config)`，启动期即初始化连接池），由注册表在 `destroy()` 时遍历关闭所有 `AutoCloseable` 数据源。

### 2. 数据源标识解析

数据源标识（sourceId）来源与优先级：

1. 类上 `@SelectSQL.dataSourceId()`；
2. 类上 `@Table.catalog()`；
3. 两者都为空或空白：视为**默认主库**（内部以 `null` 表示，日志输出为 `default`）。

说明：

- 标识会去除首尾空白；
- `default`（忽略大小写）是默认主库保留标识，**不能作为副数据源 key 配置或注册**；
- `@Table.catalog` / `@SelectSQL.dataSourceId` 仅用于**逻辑路由选择**，框架不会把它拼进 SQL 表名或 jkit DDL；因此副库 JDBC URL 必须连接到实体表实际所在库/schema（例如 MySQL 库 `app_system`）；
- 同一实体类只能绑定一个逻辑数据源；需要跨源查询时请分别通过各自 Mapper 执行或在应用层聚合结果。

解析入口：`EntityMetadataExtractor.resolveDataSourceId(Class<?>)`；结果缓存于 `EntityMetadataExtractor`，并写入 `SelectInfoModel.dataSourceId` 与 `EntityTableMetadata.dataSourceId`。

### 3. Mapper 自动路由

**`MapperRoutingBeanPostProcessor`** 在 Bean 初始化后识别 MyBatis Mapper 代理：

1. 仅处理 `Proxy.isProxyClass` 且 `InvocationHandler` 是 MyBatis `MapperProxy` 的 Bean；
2. 反射读取 `MapperProxy.mapperInterface`，通过 `MapperEntityTypeResolver.resolveEntityClass` 解析 Mapper 泛型实体；
3. 解析该实体对应的数据源标识并缓存（`ConcurrentHashMap<Class<?>, MapperRoute>`）；
4. 用 JDK 动态代理包装原 Mapper 代理，保持相同的接口集合。

每次 Mapper 方法调用流程：

```text
调用业务 Mapper 方法
  -> Object 方法（equals/hashCode/toString）：直接透传
  -> RoutingTransactionSourceGuard.checkMapperSource(sourceId)
  -> log.debug("Mapper路由上下文绑定...")
  -> SqlSourceContext.callWithExplicit(sourceId, 调用原始 Mapper 代理)
        ├── 业务方法/SQL Provider/DSL/FetchMapper/BatchUpdateExecutor 执行
        └── 结束恢复调用线程原上下文
  -> 原样抛出业务异常（受检异常通过内部包装透传）
```

特点：

- 默认源 Mapper 的 `sourceId=null` 走 `callWithExplicit(null, ...)`，会**显式清空**当前线程上下文，避免在副库 Mapper 的 default 方法中调用主库 Mapper 时串库；
- 没有实体泛型的内部 Mapper（例如 `IRawSqlSelectMapper`）跳过包装，沿用外层业务 Mapper 已绑定的上下文；
- 调用期间同一线程内嵌套的 default 方法、`this.xxx()`、`BatchUpdateExecutor` 会话、DSL 延迟取数都共享该上下文；
- 事务活动时调用前先做跨源保护校验（见下文事务设计）。

### 4. DSL 与 FetchMapper 路由

DSL/查询取数链路与普通 Mapper Provider 可能异步分离（`mapper.query()` 只返回 builder，真正取数是后续 `.fetch()`），因此不能只依赖外层 Mapper 调用期间的 ThreadLocal：

- `EntityQueryBuilder` 在**构造时**捕获 `dataSourceId`：
  - 优先 `EntityMetadataExtractor.resolveDataSourceId(entity.getClass())`；
  - 否则回退构建时的 `SqlSourceContext.current()`；
- `fetch` / `fetchOne` / `count` / `toSql` / `toSqlWithParams` 执行时都通过 `SqlSourceContext.callWithExplicit(dataSourceId, ...)` 显式绑定并恢复；
- `QueryEngine.driveSql` 按“查询模型 `SelectInfoModel.dataSourceId` → 实体元数据 → 当前线程上下文”顺序解析数据源并选择方言与组装器；
- `FetchMapper.fetch/count` 先通过 `QueryEngine.resolveDataSourceId(context, data)` 得到源标识，再用 `callWithExplicit` 包裹 `IRawSqlSelectMapper` 的内部 SQL 执行，保证方言生成 SQL 与连接选池使用同一个数据源标识；
- `EntityQueryBuilder` 的投影模式（include/exclude 列）会创建新的 `SelectInfoModel` 副本，副本会复制 `dataSourceId`，不会丢路由信息。

### 5. 方言映射整合

**`RoutingSqlSourceDialectMapping`** 以 `@Primary` 注册，实现基座 `SqlSourceDialectMapping`：

- 指定数据源标识的方言名：
  1. 优先读取路由源注册描述/配置的 `dialect`（`RoutingDataSourceRegistry.configuredDialect`）；
  2. 否则读取基座 `tbs.sql.datasource-dialects.<sourceId>`；
- 默认方言：
  1. 优先 `tbs.sql.routing.default-dialect`；
  2. 否则回退 `tbs.sql.default-dialect`；
- 如果以上都未配置，则由基座 `SqlDialectResolver` 判断：只有一个方言实现时（`source=single`）自动选中；存在多个方言实现时启动/运行期快速失败（`sql.dialect.mapping.missing`）。

所以：

- 单方言场景（如仅引入 `sql-mysql-impl`）无需为每个源重复配方言；
- 多方言场景必须保证默认源和每个副源都能解析到明确方言；
- 方言名即基座 `SqlDialectProvider.dialectName()`（`mysql` / `oracle` / `postgresql` / `sqlserver`）。

### 6. 启动期校验

**`RoutingConfigurationValidator`** 实现 `SmartInitializingSingleton`，在所有非懒加载单例初始化完成后执行：

1. 校验容器 `DataSource` Bean：
   - 至少一个（`sql.routing.datasource.missing`）；
   - 只能一个（`sql.routing.datasource.multiple`）；
   - Bean 名必须为 `dataSource`（`sql.routing.datasource.name-required`）；
   - 从最终 Bean 向下解包（最多 8 层），必须能找到 `RoutingDataSource`（`sql.routing.datasource.not-routed`），证明包装顺序正确；
2. 校验方言映射：
   - 默认数据源调用 `dialectResolver.resolve(null)`；
   - 遍历所有副数据源 `dialectResolver.resolve(sourceId)`；
   - 任一解析失败中断启动，输出对应国际化错误。

### 7. 事务设计与跨源保护

Spring 6.1 `spring-jdbc` 中没有 `LazyConnectionDataSourceTransactionManager`，本模块采用如下方式兼容 Spring Boot 默认事务管理器（如 `JdbcTransactionManager`）：

1. 事务开启阶段由 `LazyConnectionDataSourceProxy` 延迟物理连接获取（`RoutingDataSourceBeanPostProcessor` 显式 `setDefaultAutoCommit(true)`，避免 `doBegin` 中 `getAutoCommit()` 过早物化连接）；
2. 事务内首次真正执行 SQL 时，Mapper 包装器已绑定好 `sourceId`，`LazyConnectionDataSourceProxy` 才向 `RoutingDataSource` 取物理连接；
3. **`RoutingTransactionSourceGuard`** 保护：
   - `checkMapperSource(sourceId)`：Mapper 调用前，如果当前存在实际 Spring 事务，且事务已经绑定了数据源，请求源不一致则抛出 `sql.routing.transaction.source-mismatch`；
   - `recordConnectionSource(routeKey)`：`RoutingDataSource.getConnection()` 取到物理连接后，如果存在实际事务，把首次物化的源标识绑定到 `TransactionSynchronizationManager` 专用资源键，并注册 `afterCompletion` 清理回调；如果已有绑定且不一致同样快速失败。

约束与语义：

- 同一个 Spring 事务内，首次物化连接后只能继续访问同一数据源，不能切换数据源；
- 默认 `@Transactional`、`@Transactional(readOnly=true)` 下连接可以延迟到首次 SQL 物化；不承诺跨源事务；
- 如果事务显式设置了**自定义隔离级别**，Spring 事务管理器可能在 Mapper 绑定前就调用隔离级别相关方法从而提前物化连接（落到默认主库），随后访问副库 Mapper 时会被跨源保护拦截并快速失败；副库事务请使用默认隔离级别配置或拆分独立事务；
- 事务资源绑定在线程上，异步线程中的查询不属于调用线程事务，详见“多线程与异步”；
- 复杂事务传播（例如 `REQUIRES_NEW` 嵌套切换数据源）建议拆分为独立事务方法/不同线程，避免依赖当前资源键的挂起恢复细节。

### 8. 与 jkit 自动建表的关系

- 主库 jkit 自动建表继续使用 `jkit.sql.auto.*` 配置；jkit 获取到的 `DataSource` 是最终包装后的 `dataSource`（装饰器 → 延迟代理 → 路由数据源），启动/建表阶段无 Mapper 路由上下文，连接默认落到主库；
- 路由模块**不提供副库 jkit 自动建表能力**，副库实体包不会被 jkit 扫描也不会自动建表；副库表结构统一由迁移脚本/DBA 维护；
- 不要把仅存在于副库的测试/业务实体放进 `jkit.sql.auto.packages`，否则 jkit 会尝试在主库创建同名表。

### 9. 模块包结构

```text
com.tbs.sql.routing
├── autoconfig/         SqlRoutingAutoConfiguration
├── config/             RoutingProperties / RoutingSourceProperties / RoutingHikariProperties
├── datasource/         RoutingDataSource / RoutingDataSourceRegistry / RoutingSourceTarget / RoutingDataSourceBeanPostProcessor
├── dialect/            RoutingSqlSourceDialectMapping
├── i18n/               SqlRoutingMessageSourceProvider
├── mapper/             MapperRoutingBeanPostProcessor（Mapper 调用路由包装）
├── registration/       RoutingDataSourceRegistration（副源 Bean 注册描述）
├── transaction/        RoutingTransactionSourceGuard
└── validation/         RoutingConfigurationValidator
```

---

## 四、配置说明

### 1. 配置项总览

| 配置项 | 类型 | 默认值 | 说明 |
|---|---|---|---|
| `tbs.sql.routing.enable` | boolean | `false` | 路由功能总开关 |
| `tbs.sql.routing.default-dialect` | String | 无 | 默认数据源方言名，覆盖基座 `tbs.sql.default-dialect` |
| `tbs.sql.routing.sources.<sourceId>.url` | String | 必填 | 副库 JDBC URL |
| `tbs.sql.routing.sources.<sourceId>.username` | String | 无 | 副库用户名 |
| `tbs.sql.routing.sources.<sourceId>.password` | String | 无 | 副库密码 |
| `tbs.sql.routing.sources.<sourceId>.driver-class-name` | String | 无 | 驱动类名；配置后启动期预加载校验；为空时由驱动按 URL 推断 |
| `tbs.sql.routing.sources.<sourceId>.dialect` | String | 无 | 该源方言名；为空回退基座默认方言/映射 |
| `...sources.<sourceId>.hikari.pool-name` | String | `routing-<sourceId>` | Hikari 连接池名称 |
| `...hikari.minimum-idle` | Integer | Hikari 默认 | 最小空闲连接数 |
| `...hikari.maximum-pool-size` | Integer | Hikari 默认 | 最大连接数 |
| `...hikari.connection-timeout` | Long | Hikari 默认 | 获取连接超时（毫秒） |
| `...hikari.idle-timeout` | Long | Hikari 默认 | 空闲超时（毫秒） |
| `...hikari.max-lifetime` | Long | Hikari 默认 | 最大生命周期（毫秒） |
| `...hikari.connection-test-query` | String | Hikari 默认 | 连接有效性校验 SQL |

基座相关配置：

| 配置项 | 说明 |
|---|---|
| `tbs.sql.default-dialect` | 基座默认方言名，被 `tbs.sql.routing.default-dialect` 覆盖 |
| `tbs.sql.datasource-dialects.<sourceId>` | 基座数据源标识到方言名的映射，路由源自身 `dialect` 优先级更高 |

> 当前 `RoutingHikariProperties` 只暴露常用 Hikari 参数；如需要 Hikari 其他专有配置（如驱动 properties、连接初始化 SQL、leakDetectionThreshold 等），请改用 `RoutingDataSourceRegistration` 自定义构建 `HikariDataSource`。

### 2. YAML 完整示例

```yaml
spring:
  datasource:
    driver-class-name: com.mysql.cj.jdbc.Driver
    url: jdbc:mysql://127.0.0.1:3306/core_app?serverTimezone=Asia/Shanghai&characterEncoding=UTF-8&useUnicode=true&allowMultiQueries=true&nullCatalogMeansCurrent=true
    username: root
    password: ${DB_PASSWORD}
    type: com.zaxxer.hikari.HikariDataSource
    hikari:
      pool-name: HikariCP
      minimum-idle: 5
      maximum-pool-size: 20
      connection-timeout: 5000
      idle-timeout: 600000
      max-lifetime: 1800000

jkit:
  sql:
    auto:
      enabled: true
      mode: update
      packages:
        - com.tbs.shared.pojo.entity
      fail-fast: true

tbs:
  sql:
    routing:
      enable: true
      # 默认方言可选：仅一个方言模块时可省略
      default-dialect: mysql
      sources:
        app_system:
          dialect: mysql
          driver-class-name: com.mysql.cj.jdbc.Driver
          url: jdbc:mysql://127.0.0.1:3306/app_system?serverTimezone=Asia/Shanghai&characterEncoding=UTF-8&useUnicode=true&allowMultiQueries=true&nullCatalogMeansCurrent=true
          username: root
          password: ${APP_SYSTEM_DB_PASSWORD}
          hikari:
            pool-name: app-system-pool
            minimum-idle: 2
            maximum-pool-size: 10
            connection-timeout: 5000
            idle-timeout: 600000
            max-lifetime: 1800000
            connection-test-query: SELECT 1
```

注意示例中主库连接 `core_app`，副库 `app_system` 连接的是表实际所在库；`@Table.catalog="app_system"` 只负责选副库连接池，不会给表名加 schema 前缀。

### 3. 数据源标识与方言映射示例

多方言并存时：

```yaml
tbs:
  sql:
    default-dialect: mysql
    datasource-dialects:
      report: oracle
  routing:
    enable: true
    sources:
      app_system:
        dialect: mysql          # 路由源配置优先于上面 datasource-dialects
        # ...
      report:
        # 未配置 dialect，回退 tbs.sql.datasource-dialects.report = oracle
        # ...
```

---

## 五、使用指南

### 1. 实体绑定数据源

实体必须标注 `@Entity` + `@Table`（或类级 `@SelectSQL`），字段使用 `@Column(name = "...")` 显式映射列名：

```java
@Getter
@Setter
@Entity
@Table(name = "wecom_contract", catalog = "app_system")
public class WecomContractEntity {

    @Id
    @Column(name = "id")
    private Long id;

    @Column(name = "create_time")
    private Date createTime;

    @Column(name = "update_time")
    private Date updateTime;

    @Column(name = "user_id")
    private String userId;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "work_no")
    private String workNo;

    @Column(name = "flag")
    private Integer flag;
}
```

类级自定义 SQL 实体：

```java
@Entity
@Table(name = "wecom_contract", catalog = "app_system")
@SelectSQL(value = "SELECT id, user_id AS userId FROM wecom_contract", dataSourceId = "app_system")
public class WecomContractView {
    // 字段省略
}
```

`@SelectSQL.dataSourceId` 非空时优先于 `@Table.catalog`。

### 2. 定义 Mapper 并扫描

```java
@Mapper
public interface WecomContractMapper extends IFrameworkMapper<WecomContractEntity, Long> {
}
```

确保该接口被 MyBatis 扫描到（已有 `@MapperScan` 覆盖其包或新增扫描配置）。Mapper 泛型实体必须能解析，否则 `MapperEntityBindingRegistry` 启动/运行期报 `sql.mapper.entity.type.unresolved`。

> 实体未加入 `@SqlEntityScan` 扫描范围不会阻断启动，只会输出告警并跳过启动期元数据预热，运行期首次访问时惰性加载元数据；如需消除告警/预热缓存可将对应实体包加入 `@SqlEntityScan`。

### 3. 查询与写入方式

实体绑定后以下入口自动路由到 `app_system`：

```java
// 1) GenericMapper CRUD
List<WecomContractEntity> list = mapper.select(new WecomContractEntity());
WecomContractEntity one = mapper.selectByPrimaryKey(15606810923L);
int count = mapper.selectCount(new WecomContractEntity());
int inserted = mapper.insert(entity);
int updated = mapper.updateByPrimaryKeySelective(entity);
int deleted = mapper.deleteByPrimaryKey(id);

// 2) 批量操作
int batch = mapper.insertList(records);
int updatedRows = mapper.updateByPrimaryKeyList(records);

// 3) DSL 流式查询
WecomContractEntity sample = mapper.query()
    .where()
    .equal(WecomContractEntity::getUserId, "15606810923")
    .pour()
    .fetchOne();
List<WecomContractEntity> page = mapper.query()
    .where()
    .equal(WecomContractEntity::getFlag, 1)
    .pour()
    .getPageLimitSupport().orElseThrow()
    .pageOf(1L, 10L)
    .pour()
    .fetch();

// 4) QO / 资源 SQL
List<WecomContractEntity> byQo = mapper.queryByQO(qo, page, WecomContractEntity.class);
Integer qoCount = mapper.countByQO(qo, WecomContractEntity.class);

// 5) 编程式 DSL（不通过 Mapper Bean）
List<WecomContractEntity> dsl = QueryEngine.getEntityQueryWrapper(WecomContractEntity.class)
    .query().where().equal(WecomContractEntity::getFlag, 1).pour().fetch();
```

所有路径最终都会：

- 解析 `sourceId=app_system`；
- 选择该源配置的方言/组装器（如 `mysql`）；
- 在 `SqlSourceContext` 绑定 `app_system`；
- 由 `RoutingDataSource` 从 `app_system` 连接池取连接；
- 调用结束恢复线程上下文。

### 4. 通过 Bean 注册副数据源

不想写在 YAML 里时，注册普通描述 Bean（**不要返回 `DataSource` Bean**）：

```java
@Configuration
public class RoutingDataSourceConfig {

    @Bean
    public RoutingDataSourceRegistration reportSource() {
        return RoutingDataSourceRegistration.builder("report")
            .dialect("oracle")
            .dataSource(() -> {
                HikariConfig config = new HikariConfig();
                config.setJdbcUrl("jdbc:oracle:thin:@//127.0.0.1:1521/ORCLPDB1");
                config.setUsername("report_user");
                config.setPassword(System.getenv("REPORT_DB_PASSWORD"));
                config.setPoolName("report-pool");
                config.setMaximumPoolSize(10);
                return new HikariDataSource(config);
            })
            .build();
    }
}
```

也可以直接传入已有 `DataSource` 实例：

```java
RoutingDataSourceRegistration.builder("report")
    .dialect("mysql")
    .dataSource(existingDataSource)
    .build();
```

注意：注册表会接管该 `DataSource` 的生命周期，容器关闭时会调用其 `close()`（若实现 `AutoCloseable`），不要把它同时注册成 Spring Bean 或在别处共享。

### 5. app 模块中的实机测试样例

仓库 `app` 模块已提供一组验证用样例（仅用于测试，不属于框架 API）：

- 配置：`app/src/main/resources/application-db.yml` 中 `tbs.sql.routing.sources.app_system`；
- 实体：`com.tbs.app.routingtest.entity.WecomContractEntity`（`@Table(name = "wecom_contract", catalog = "app_system")`）；
- Mapper：`com.tbs.app.routingtest.mapper.WecomContractMapper`；
- 扫描配置：`com.tbs.app.routingtest.config.RoutingTestMapperConfig`；
- 测试接口：`POST /public/wecomContractTest`（`PublicTestController`），返回 `wecom_contract` 记录数与指定主键样例记录。

调用后可在 debug 日志确认：

```text
解析实体数据源标识：entityClass=...WecomContractEntity, ..., tableCatalog=app_system, resolvedDataSourceId=app_system
Mapper路由上下文绑定：mapperInterface=...WecomContractMapper, sourceId=app_system, method=selectCount
解析SQL方言完成：dataSourceId=app_system, mappedDialect=mysql, ...
路由数据源获取连接：sourceId=app_system, target=...HikariDataSource
恢复SQL数据源上下文：dataSourceId=app_system, restoredDataSourceId=default
```

---

## 六、多线程与异步

### 1. 上下文模型

`SqlSourceContext` 使用普通 `ThreadLocal`，**不会自动透传到线程池、`CompletableFuture`、`@Async` 或虚拟线程池**；其 API 语义：

- `callWith(sourceId, action)` / `runWith(sourceId, action)`：`sourceId` 为空或空白时**不改变**当前上下文；
- `callWithExplicit(sourceId, action)` / `runWithExplicit(sourceId, action)`：`sourceId` 为空或空白时**显式切换为默认数据源**（清空当前线程上下文），结束后恢复原上下文；Mapper 路由包装器使用该 API 防止嵌套串库；
- `wrap(Runnable)` / `wrap(Supplier<T>)` / `wrap(Callable<T>)`：捕获调用线程当时的数据源上下文，在目标线程显式绑定执行并在结束后恢复目标线程原上下文。

### 2. 各场景跨线程行为

| 场景 | 线程 A 构建/调用，线程 B 执行实际 SQL | 是否需要手动传上下文 |
|---|---|---|
| Mapper CRUD / default 方法 | 线程 B 调用 Mapper 时由 `MapperRoutingBeanPostProcessor` 按实体元数据绑定 | 不需要 |
| 实体 DSL Builder（`mapper.query()` 或 `QueryEngine.getEntityQueryWrapper(Entity.class).query()` 后 `.fetch()`） | `EntityQueryBuilder` 构造时已捕获 `dataSourceId`，`fetch/fetchOne/count/toSql/toSqlWithParams` 显式绑定 | 实体有 `catalog`/`selectSQL.dataSourceId` 时不需要 |
| 资源 SQL / 无 `dataSourceId` 的编程式上下文 | 线程 B 没有 ThreadLocal，回退默认源 | 需要 `SqlSourceContext.wrap(...)` 或显式 `runWith/callWith` |
| 直接注入 `FetchMapper` 但对非实体查询无元数据 | 依赖执行线程上下文 | 需要 `wrap` 或外层 Mapper 调用 |
| `@Transactional` 内的异步任务 | 事务 ThreadLocal/连接资源绑定在调用线程，线程 B 使用独立连接与新事务边界 | 异步不参与原事务，需自行拆分事务 |

### 3. 使用示例

```java
// 线程 A：捕获当前数据源上下文下发异步任务
String sourceId = SqlSourceContext.current();
executor.submit(SqlSourceContext.wrap(() -> {
    // 目标线程中恢复 sourceId（若捕获时为 null 则显式默认源）
    // 这里可执行依赖 SqlSourceContext.current() 的编程式查询
}));

// Supplier / Callable
CompletableFuture<List<Row>> future = CompletableFuture.supplyAsync(
    SqlSourceContext.wrap(() -> queryByProgrammaticSql(...)));

Future<Integer> f = executor.submit(
    SqlSourceContext.wrap((Callable<Integer>) () -> countByProgrammaticSql(...)));
```

### 4. 并发注意事项

- **不要并发复用同一个 `EntityQueryBuilder`**：builder 内部集合/where 子句是可变的；先完成构建，再通过 `ExecutorService.submit` / `CompletableFuture` 等具有 happens-before 保证的方式发布到目标线程执行 `.fetch()`；
- **不要并发修改同一查询实体模板**：`QueryEngine` 对查询实体模板存在类级缓存，`.access(...)` / `.op(...)` 会修改模板对象；并发请求建议只使用 `.where()` 条件 DSL，或在各线程使用独立实体/条件；
- **异步取数不继承事务**：跨线程执行时不要假设与原事务原子性；需要事务时在目标线程/目标方法重新开启；
- **事务保护仅覆盖同线程事务**：线程 B 不在调用线程的事务中，`RoutingTransactionSourceGuard` 不会把它视作原事务跨源操作；
- **异常安全恢复**：所有上下文绑定均在 `finally` 中恢复/清理，避免线程池复用导致 ThreadLocal 污染，但业务方自己调用 `SqlSourceContext` API 时也应遵循同样语义。

---

## 七、注意事项与限制

### 1. 启动与 Bean 约束（强校验）

- 开路由后容器必须有且仅有一个 `DataSource` Bean，且 Bean 名必须为 `dataSource`；
- 不要把副库注册成 `@Bean DataSource`，否则 Spring Boot 自动配置会退避或触发 `sql.routing.datasource.multiple`；
- 默认数据源包装链必须包含 `RoutingDataSource`，否则 `sql.routing.datasource.not-routed` 启动失败；如自定义了 `DataSource` BeanPostProcessor/AOP 代理，需确保不破坏路由包装链顺序（路由 BPP 优先级最高）；
- 保留标识 `default` 不区分大小写，不能作为副源 key；
- 副源配置与 Bean 注册的 `sourceId` 会去除首尾空白后按精确值判重；`default` 保留判断忽略大小写，重复注册启动失败；
- 副源 key 会去除首尾空白，`url` 不能为空；配置的 `driver-class-name` 会在启动期 `Class.forName` 预加载，缺失驱动快速失败；
- 副库连接池在启动期即创建并初始化连接，数据库不可达会启动失败（fail-fast）；可用 `hikari.connection-timeout` 控制等待，但不会跳过初始化；
- 数据源在启动期完成注册，运行期不支持动态增删或重建源；配置中心刷新后新增/修改源不会自动生效，需要重启应用。

### 2. 数据源标识与 SQL/DDL

- `catalog` / `dataSourceId` 不参与 SQL 表名限定，也不被 jkit 用于建表库选择；副库 URL 必须指向目标库；
- 一个实体类只能对应一个数据源；同一业务操作跨多个库时请在 Service 层分别调用不同数据源 Mapper 并在内存聚合，不要试图用同一 SQL JOIN 跨库；
- 实体数据源标识未注册时，运行期获取连接抛出 `sql.routing.source.not-registered`，不会静默回退主库（避免写错库）。

### 3. 事务限制

- 同一 Spring 事务首次物化连接后不可切换数据源，切换触发 `sql.routing.transaction.source-mismatch`；
- 不支持跨源事务、跨源 JTA/XA；需要跨库一致性时改用最终一致性方案或独立事务补偿；
- 自定义事务隔离级别可能提前物化连接导致副源事务被跨源保护拦截；副库事务保持默认隔离级别；
- `REQUIRES_NEW` 等嵌套挂起场景建议拆分为独立事务方法，不要在同一 Service 方法内自由切换副库；
- 异步线程中的 SQL 不属于调用线程事务，跨线程事务一致性需业务自行保证。

### 4. MyBatis / 装饰器/第三方集成

- Mapper 路由包装依赖 MyBatis Mapper 产品 Bean 为 `MapperProxy` 的 JDK 动态代理；如果有其他更高优先级 BeanPostProcessor 提前把 Mapper 包成其它代理类型，可能跳过路由包装（排查日志：`Mapper路由上下文绑定` / `Mapper无实体泛型` / `读取 MyBatis MapperProxy.mapperInterface 字段失败`）；
- 内部 Mapper（无实体泛型）不包装，必须在外层业务 Mapper/default 方法或 `SeqSourceContext` 上下文中执行，直接编程式调用时需要自行绑定上下文；
- `TbsDataSourceDecorator` 装饰开启时 SQL 观测日志的 `数据源=dataSource` 仍是外层装饰器 Bean 名，不是逻辑路由源；路由源看 `RoutingDataSource`、`SqlSourceContext`、`GenericSqlProvider`、`SqlDialectResolver` 的 debug 日志；
- 连接准入限流 `ConnectionAdmissionLimiter` 等装饰层拦截按外层 `dataSource` 入口统计，不按逻辑源细分；
- 主库 jkit 自动建表仍走最终装饰后路由数据源并默认落主库；副库无 jkit 同步，不要依赖 jkit 为副库建表/补列；
- 注意测试/副库专用实体不要放进 `jkit.sql.auto.packages`，避免主库被自动建同名表。

### 5. 其他

- 路由实现假定 MyBatis 使用同一容器 `DataSource`，手动创建其他 `SqlSessionFactory`/直连 JDBC 且绕过容器 `DataSource` 的代码不受本模块路由管理；
- `RoutingDataSource.getConnection(user, password)` 只做路由转发，不改变源池用户名密码配置；
- 副库连接池由注册表统一关闭；若通过 `RoutingDataSourceRegistration.dataSource(DataSource)` 传入外部实例，需确认没有其他组件重复关闭它。

---

## 八、国际化错误与日志排查

### 1. 国际化资源

模块注册消息源 `SqlRoutingMessageSourceProvider`，basename 为 `messages-sql-routing`，优先级 `-490`，资源文件：

- `src/main/resources/messages-sql-routing.properties`（中文）
- `src/main/resources/messages-sql-routing_en_US.properties`（英文）

错误 key：

| key | 触发场景 |
|---|---|
| `sql.routing.source.id.empty` | 副源标识为空/空白 |
| `sql.routing.source.id.reserved` | 副源标识为保留名 `default` |
| `sql.routing.source.duplicate` | 配置与 Bean 注册的 sourceId 重复 |
| `sql.routing.source.config-missing` | 配置源内容为空 |
| `sql.routing.source.url.empty` | 配置源缺少 `url` |
| `sql.routing.source.supplier.empty` | Registration 未提供 DataSource 供应器 |
| `sql.routing.source.datasource.null` | Registration 供应器返回 null |
| `sql.routing.source.registration-null` | 容器中存在 null Registration Bean |
| `sql.routing.source.driver-not-found` | 配置的 JDBC 驱动类无法加载 |
| `sql.routing.source.not-registered` | 实体/查询使用了未注册的 sourceId |
| `sql.routing.pool.create.failed` | 连接池创建/Registration 供应器执行失败 |
| `sql.routing.transaction.source-mismatch` | 同一事务内跨数据源切换 |
| `sql.routing.datasource.missing` | 未找到默认 `DataSource` Bean |
| `sql.routing.datasource.multiple` | 容器存在多个 `DataSource` Bean |
| `sql.routing.datasource.name-required` | 默认数据源 Bean 名称不是 `dataSource` |
| `sql.routing.datasource.not-routed` | 默认 `dataSource` 未被路由数据源包装 |

基座方言相关错误 key 在 `sql-impl` 的 `messages-sql*.properties`，例如 `sql.dialect.mapping.missing`、`sql.dialect.not-found`、`sql.dialect.duplicate` 等。

### 2. Debug 日志链路

开启 `logging.level.com.tbs.sql: debug` 后，一次正常的副库查询通常可按顺序看到：

1. `EntityMetadataExtractor`：解析实体 `dataSourceId`（`@SelectSQL.dataSourceId` / `@Table.catalog`，默认 `default`）；
2. `MapperRoutingBeanPostProcessor`：Mapper Bean 包装（启动期）与每次调用绑定（`sourceId`、`method`）；
3. `SqlSourceContext`：上下文绑定（`explicit=true/false`、`previousDataSourceId`、线程名）与恢复；
4. `GenericSqlProvider`：SQL 生成开始/完成（`entityClass`、`dataSourceId`、最终 SQL）；
5. `SqlDialectResolver`：方言解析结果（`mappedDialect`、`defaultDialect`、`selectedDialect`、`source=single/default/mapping`）；
6. `QueryEngine`：DSL 查询方言路由与 SQL 组装结果（`select/where/order/group/limit`）；
7. `RoutingDataSource`：连接或连接池创建路由：`路由数据源获取连接：sourceId=..., target=...`；
8. `RoutingDataSourceRegistry`：连接池创建/注册/关闭、注册表初始化/销毁；
9. `RoutingTransactionSourceGuard`：事务数据源绑定、跨源校验失败、事务清理；
10. `RoutingConfigurationValidator`：启动期默认数据源包装校验、默认源/副源方言解析与最终校验通过。

`SqlSourceContext` 日志中：

- `explicit=true` 表示 Mapper/DSL/FetchMapper 的显式绑定；
- `explicit=false` 通常是 `GenericSqlProvider`、`QueryEngine` 内部按同一数据源做的二次绑定（`previousDataSourceId` 相同），属于正常现象；
- `restoredDataSourceId=default` 表示结束后已恢复到默认主库上下文。

### 3. 常见排查

| 现象 | 排查方向 |
|---|---|
| 启动报 `未找到默认数据源 Bean` | 检查是否启用了 `spring.datasource` 自动配置，或自定义 DataSource 是否命名为 `dataSource` |
| 启动报 `容器中存在多个 DataSource Bean` | 不能用 `@Bean DataSource` 注册副库，改用 `tbs.sql.routing.sources` 或 `RoutingDataSourceRegistration` |
| 启动报副源方言无法解析（`sql.dialect.mapping.missing`） | 多方言并存时给每个副源配 `dialect`，或补 `tbs.sql.datasource-dialects`/`tbs.sql.default-dialect` |
| 运行报 `未注册的数据源标识[...]` | 检查实体 `@Table.catalog` / `@SelectSQL.dataSourceId` 与配置 key 是否完全一致（大小写、空白） |
| 事务内报 `当前事务已绑定数据源[...]不能切换` | 同一事务或嵌套方法中调用了不同数据源的 Mapper；拆分事务或调整调用顺序/改为异步无事务方案 |
| 控制台没有命中副库连接池 | 打开 `com.tbs.sql: debug`，按上述链路确认 `MapperRoutingBeanPostProcessor`、`FetchMapper`、`RoutingDataSource` 日志中的 `sourceId`；确认实体类是否被正确扫描/加载且 `@Table.catalog` 不为空 |
| 副库建表不存在/无 DDL | 本模块不做副库 jkit 建表，请通过迁移脚本手工建表；主库 jkit 配置不要包含副库专用实体包 |
