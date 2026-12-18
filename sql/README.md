# SQL 模块 - 注解驱动 SQL 查询框架

## 模块概述

SQL 模块（`com.tbs:sql-api` / `sql-impl` / 各方言实现模块）是基于 MyBatis 的**注解驱动 SQL 构建框架**（Java 21），核心目标是消除手写 SQL 与 XML 映射：通过注解描述查询语义，框架自动完成 SQL 生成、参数绑定、结果映射与分页排序。

四种查询方式覆盖不同场景：

| 方式 | 入口 | 适用场景 |
|------|------|----------|
| **DSL 流式查询** | `QueryEngine.getEntityQueryWrapper(Xxx.class).query()` | 类型安全、条件动态的编程式查询 |
| **注解查询对象（QO）** | `Mapper.queryByQO(qo, page, Xxx.class)` | 前端多条件筛选、固定查询契约 |
| **资源 SQL 文件** | 继承 `AbstractResourceCriteria` | 复杂 JOIN / 多方言 SQL，需外置维护 |
| **类级自定义 SQL** | 查询模型标注 `@SelectSQL` | 与实体强绑定的简短固定 SQL |

其他能力：**字段自动填充**（ID/时间）、**SQL 执行观测**（日志/耗时/慢 SQL 告警）、**WHERE 拦截器**（数据权限/逻辑删除）、**多数据库方言**（MySQL/Oracle/PostgreSQL/SQL Server）、**DataSource 装饰与 JDBC 执行拦截**（阻断/放行）、**编程式事务**。

技术底座：`sql-api` 依赖 `mybatis-spring-boot-starter`、纯注解包 `jakarta.persistence-api`（仅用于 `@Table`/`@Column` 等元数据，不含 Hibernate）、集成自动建表能力的 `jkit-sql-auto-spring-boot-3` 与 `com.tbs:common`；具体 JDBC 驱动由各数据库方言实现模块携带（如 `sql-mysql-impl` 携带 `com.mysql:mysql-connector-j`，版本由根 pom 管控、已排除仅 X DevAPI 需要的 `protobuf-java`）。通用 CRUD 由 `GenericMapper` 自实现，不依赖外部通用 Mapper 框架。

## 模块结构

```
sql/                              # 聚合 pom
├── sql-api/                      # 契约层（不携带 JDBC 驱动 / 中间件客户端）
│   └── com/tbs/sql/
│       ├── annotation/           #   全部注解（@SelectSQL/@QueryField/@SqlAutoValue/@LogicDeleteEntity…）
│       ├── properties/           #   SqlProperty（tbs.sql）
│       ├── service/              #   IQueryEngine（查询引擎门面）
│       ├── dsl/                  #   流式查询接口 + clause/
│       ├── builder/              #   SqlDriver / ISqlBuildContext / ImportedISqlBuildContext 等契约
│       ├── criteria/             #   IQueryCriteria / IPage / Abstract*Criteria / DefaultEntityCriteria
│       ├── mapper/               #   IFrameworkMapper / GenericMapper / SmartQueryMapper / IRawSqlSelectMapper + MapperEntityTypeResolver / MapperEntityBindingRegistry + GenericSqlProvider / RawSqlSelectProvider / ConditionBuilder
│       ├── dialect/              #   SqlDialect + I{Select,Where,Order,Group,Limit,Insert,Update,Delete}Extractor 接口
│       ├── assembler/            #   ISqlAssembler
│       ├── datasource/           #   JdbcExecutionInterceptor + model（裁决上下文/命令类型）
│       ├── interceptor/          #   SqlComposeInterceptor（WHERE 改写 SPI）
│       ├── provider/             #   IAutoValueProvider / ICustomWhereProvider + IdAutoProvider / DateValueAutoProvider
│       ├── order/                #   IQueryOrderBy / IQueryOrderedModel / OrderedModel
│       ├── metadata/ · model/ · enums/ · constants/ · exception/   # 元数据、模型、枚举、常量、异常
│       └── util/                 #   SqlUtils（表名/列名解析）、SqlTextUtils（SQL 文本工具）
├── sql-impl/                     # 核心引擎（依赖 sql-api）
│   └── com/tbs/sql/
│       ├── autoconfig/           #   SqlAutoConfiguration + DataSourceDecorationConfiguration（均 @AutoConfiguration）
│       ├── service/              #   QueryEngine（实现 IQueryEngine）
│       ├── dsl/impl/             #   EntityQueryBuilder / EntityWhereClause 等 DSL 实现
│       ├── builder/              #   AbstractSqlDriver / EntitySqlDriver
│       ├── assembler/impl/       #   DefaultSqlAssembler
│       ├── dialect/extractor/    #   Common*Extractor（含 CommonAssembler）
│       ├── datasource/           #   DataSource 装饰 + JDBC 执行拦截 impl
│       ├── interceptor/          #   SqlAutoFillInterceptor / SqlLogicDeleteIntercepter
│       ├── order/impl/           #   Asc/Desc/OrderedModelOrderImpl
│       ├── util/                 #   TransactionUtil（编程式事务）
│       └── i18n/ · resources     #   SqlMessageSourceProvider + messages-sql*.properties + AutoConfiguration.imports
├── sql-routing-impl/             # 多数据源路由功能包：RoutingDataSource + 副源配置/Bean 注册 + Mapper 路由上下文 + 延迟连接事务兼容 + 方言映射（开关 tbs.sql.routing.enable）
├── sql-mysql-impl/               # MySQL 方言：MysqlDialectProvider（持有 MysqlDialect/MysqlLimitExtractor/DefaultSqlAssembler）+ mysql 驱动
├── sql-oracle-impl/              # Oracle 方言：OracleDialectProvider（持有 OracleDialect/OracleLimitExtractor/OracleAssembler）
├── sql-postgresql-impl/          # PostgreSQL 方言：PostgreSqlDialectProvider（持有 PostgreSqlDialect/PostgreSqlSelectExtractor/DefaultSqlAssembler）
└── sql-sqlserver-impl/           # SQL Server 方言：SqlServerDialectProvider（持有 SqlServerDialect/SqlServerLimitExtractor/SqlServerAssembler）
```

> `sql-api` 同时通过 `SqlDialectProvider` + `SqlDialectRegistry` + `SqlDialectResolver` 支持多方言实现并存，并按实体解析出的数据源标识路由方言与 SQL 组装器；`@Table.catalog` / `@SelectSQL.dataSourceId` 为数据源标识来源（空/空白表示默认主库）。

## 快速开始

### 1. 依赖引入

引擎模块 + 一个数据库方言模块（决定 `SqlDialect` 与 JDBC 驱动）：

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>sql-impl</artifactId>
</dependency>
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>sql-mysql-impl</artifactId>
</dependency>
```

### 2. 启用（自动配置，无需注解）

引入 `sql-impl` 与某个方言模块即自动装配：`SqlAutoConfiguration` 注册引擎/拦截器/事务管理并扫描 `com.tbs.sql.mapper`；方言模块的 `*DialectAutoConfiguration` 提供 `SqlDialect`、八个 Extractor 与 `ISqlAssembler` Bean。应用启动类**不再需要** `@EnableTbsSql` / `@UseMysql` 等注解。

```java
@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

> 换数据库只换方言模块（`sql-oracle-impl` / `sql-postgresql-impl` / `sql-sqlserver-impl`）；多个方言模块可同时引入，各自只注册一个 `SqlDialectProvider`，由基座注册表按方言名称解析；仅一个方言实现且未配置 `tbs.sql.default-dialect` 时自动选中该实现。

### 3. DSL 流式查询

```java
// 条件 + 排序 + 分页（pageOf 页码从 1 开始）
List<User> users = QueryEngine.getEntityQueryWrapper(User.class).query()
    .where()
    .equal(User::getStatus, 1)
    .like(User::getName, "张")
    .andInclude(w -> w.greaterThan(User::getAge, 18).or().equal(User::getVip, true))
    .pour()
    .getOrderSupport().ifPresent(o -> o.orderByDesc(User::getCreateTime).orderByAsc(User::getName))
    .getPageLimitSupport().ifPresent(p -> p.pageOf(1L, 10L))
    .fetch();

// 单条与计数
User one = QueryEngine.getEntityQueryWrapper(User.class).query().where()
    .equal(User::getId, 1L).pour().fetchOne();
Integer total = QueryEngine.getEntityQueryWrapper(User.class).query().where()
    .equal(User::getStatus, 1).pour().count();
```

实体需标注 JPA `@Table`（表名）与 `@Column`（列名），框架据此生成 SELECT。未声明列名时按驼峰转下划线推导，与 jkit-sql-auto 的默认列名推导不完全一致，故实体必须显式声明 `@Column`；父类声明的字段同样参与映射。

## SQL 构建流水线

```
查询条件来源（DSL where / @QueryField 注解 / 原始 SQL）
        ↓
WhereCompose（条件树：WhereNode 递归组合，节点内 ConnectorEnum 连接）
        ↓  SqlComposeInterceptor 链（按 order 升序，可改写条件树：数据权限、逻辑删除）
        ↓
SqlDriver（EntitySqlDriver 等）装配 SelectInfo / WhereInfo / OrderInfo / GroupInfo / LimitInfo
        ↓
SqlDialect 各 Extractor（Select/Where/Order/Group/Limit/Insert/Update/Delete）分别生成 SQL 片段（方言差异封装在此）
        ↓
ISqlAssembler 按 SELECT → WHERE → GROUP BY → ORDER BY → LIMIT 顺序拼接
        ↓
FetchMapper → IRawSqlSelectMapper 执行 → Map 转实体（BeanUtil.mapToBean）
```

参数绑定一律走**预编译占位符** `#{_prs.xxx}`：条件值只进入参数映射，不会以字面量出现在 SQL 文本中（日志里的语句因而也不含业务值）。

## 基座能力说明（sql-api / sql-impl）

以下能力由 SQL 基座模块先行提供，多数据源路由包 `sql-routing-impl` 只消费这些基座能力，不重复实现。

### 1. 实体元数据数据源标识解析

数据源标识（逻辑数据源名）统一从实体类元数据读取，入口为 `EntityMetadataExtractor.resolveDataSourceId(Class<?>)`：

- 来源优先级：`@SelectSQL.dataSourceId()` > `@Table.catalog()`；
- 值去除首尾空白；未标注或空白返回 `null`，表示**默认数据源**（日志中统一展示为 `default`）；
- 解析结果写入：
  - `SelectInfoModel.dataSourceId`（读 SQL 元数据，供 `QueryEngine`、`FetchMapper`、`EntitySqlDriver` 使用；投影副本会复制该字段）；
  - `EntityTableMetadata.dataSourceId`（写 SQL 元数据，供 `GenericSqlProvider` / `GenericMapper` 使用）；
- 结果缓存在 `EntityMetadataExtractor` 中，结构变更可调用 `clearCache(Class)` / `clearCache()` 清理；
- `@Table.catalog` / `@SelectSQL.dataSourceId` 仅作逻辑路由标识，**不会拼入 SQL 表名限定或 DDL**；实体表实际所在库由对应数据源的 JDBC URL 决定。

线程上下文由 `SqlSourceContext`（`com.tbs.sql.datasource.context`）维护：

| API | 说明 |
|---|---|
| `current()` | 取当前线程绑定的数据源标识，未绑定时返回 `null`（默认源） |
| `callWith(sourceId, Supplier)` / `runWith(sourceId, Runnable)` | 非空时临时绑定并执行；传空/空白**保持当前上下文不变**，结束后恢复 |
| `callWithExplicit(sourceId, Supplier)` / `runWithExplicit(sourceId, Runnable)` | 显式绑定；传空/空白会**清空当前上下文切到默认源**，结束后恢复，避免嵌套调用串库 |
| `wrap(Runnable)` / `wrap(Supplier)` / `wrap(Callable)` | 捕获调用线程上下文，在异步/线程池目标线程显式恢复并在结束后还原 |

上下文基于普通 `ThreadLocal`，不自动跨线程传播；绑定/恢复均带 DEBUG 日志（`绑定SQL数据源上下文` / `恢复SQL数据源上下文`）。

### 2. 多方言并存与按数据源选择方言

方言模块不再注册互相冲突的 `SqlDialect` / `ISqlAssembler` Bean，而是每个方言模块注册一个 `SqlDialectProvider`：

- `SqlDialectProvider`：`dialectName()`、`dialect()`、`assembler()`；
- `SqlDialectRegistry`：收集容器内所有 `SqlDialectProvider`，按方言名建立不可变映射，校验空名/重复/空实例/空组装器；
- `SqlSourceDialectMapping`：数据源标识 → 方言名、默认方言名映射；基座默认实现 `PropertySqlSourceDialectMapping` 读取 `SqlProperty`；
- `SqlDialectResolver`：按数据源标识解析 `ResolvedSqlDialect`（方言 + 组装器），解析优先级：
  1. `tbs.sql.datasource-dialects.<sourceId>` 映射；
  2. `tbs.sql.default-dialect` 默认方言；
  3. 容器中只有唯一一个 `SqlDialectProvider` 时自动选中（日志 `source=single`）；
  4. 多方言并存且以上都未配置时断言失败（`sql.dialect.mapping.missing`）。

配置项（`SqlProperty`，前缀 `tbs.sql`）：

```yaml
tbs:
  sql:
    default-dialect: mysql              # 默认数据源使用；多方言并存时必填，单方言可省略
    datasource-dialects:
      report: oracle                   # sourceId=report 的实体查询使用 oracle 方言
```

解析器统一接入所有 SQL 路径：

- `QueryEngine.driveSql` 按查询数据/实体元数据/当前上下文解析源标识后选择方言与组装器；
- `GenericSqlProvider` 的 `insert/select/update/delete` 等方法先用实体 `dataSourceId` 绑定 `SqlSourceContext`，再取当前方言生成 SQL；静态 SQL 缓存键包含方言名，避免多方言混用缓存；
- `GenericMapper.insertList` 通过 `SqlDialectResolver.resolveForEntity(entity)` 获取方言的 `IInsertExtractor` 计算批量上限；
- `EntityTableMetadataInitializer` 启动期按每个实体解析对应方言预热 SELECT 片段；
- `SqlIdentifierUtils.current()` 取当前数据源方言的标识符引用器；
- 扩展新库：新增方言模块实现 `SqlDialect` + 差异 Extractor + `SqlDialectProvider`，自动配置注册 Provider 并在 `AutoConfiguration.imports` 登记，见“七、数据库方言”。

### 3. 单 SqlSessionFactory + MyBatis 执行链路

基座保持**单 `DataSource` + 单 `SqlSessionFactory` + 单 MyBatis Mapper 扫描**，不按数据源拆分 SqlSessionFactory：

- `SqlAutoConfiguration` 注册 `FetchMapper`、`BatchUpdateExecutor` 等单例，均由容器唯一的 `SqlSessionFactory` 提供会话；
- MyBatis 的普通 CRUD / 自定义 SQL / `queryByQO` 与 DSL 取数都走同一 Mapper 代理体系，区别只在取数执行前的数据源标识解析与上下文绑定；
- `QueryEngine.resolveDataSourceId(context, data)` 的优先级：`SelectInfoModel.dataSourceId` → 上下文实体元数据 `resolveDataSourceId` → `SqlSourceContext.current()`；
- `FetchMapper.fetch/count` 在调用内部 `IRawSqlSelectMapper` 前以解析出的源标识做 `callWithExplicit` 绑定，保证方言生成 SQL 与实际连接路由一致；
- `EntityQueryBuilder` 构造时捕获实体元数据/当前上下文的数据源标识，在 `fetch/fetchOne/count/toSql/toSqlWithParams` 时显式绑定，支持跨线程延迟执行；
- `BatchUpdateExecutor` 直接使用同一个 `SqlSessionFactory` 打开会话，事务内沿用 Spring 绑定连接，非事务时由当前上下文决定路由；
- 多数据源场景下如何把 `SqlSourceContext` 与宿主的 `dataSource` 关联（`MapperRoutingBeanPostProcessor`、`RoutingDataSource`、副库连接池注册等），由独立功能包 `sql-routing-impl` 完成，详见 [sql-routing-impl/README.md](sql-routing-impl/README.md)。

### 4. DataSource 装饰与 JDBC 执行拦截

由 `sql-impl` 的 `DataSourceDecorationConfiguration` / `DataSourceDecorationPostProcessor` / `TbsDataSourceDecorator` 提供，总开关 `tbs.sql.enable-datasource-intercept` 默认 `false`：

- 开启后仅装饰容器内唯一的 `DataSource` Bean（多候选时只装饰 `@Primary`，无 `@Primary` 跳过并告警），将其包装为 `TbsDataSourceDecorator`；
- `JdbcExecutionInterceptor` SPI 在连接获取阶段与语句执行阶段做拦截裁决（放行/拒绝）；`SqlExecutionLogInterceptor` 等按 `onExecutionCompleted` 输出 SQL 日志、耗时、慢 SQL 告警；
- 该装饰层只做拦截与观测，不承担数据源路由；多数据源路由包在其内部再包装 `RoutingDataSource`，最终链为装饰器 → 延迟连接代理 → 路由数据源；
- 完整配置、拦截器示例、能力边界见下文“六、DataSource 装饰与 JDBC 执行拦截”。

## 一、DSL 流式查询

### 入口：QueryEngine

```java
QueryEngine.getEntityQueryWrapper(User.class);              // 无参构造创建实体
QueryEngine.getEntityQueryWrapper(User.class, User::new);   // 自定义实体供应商
QueryEngine.getEntityQueryWrapper(existingUser);            // 复用已有对象（自动继承字段值）
```

`QueryEngine` 实现 `IStartup`，启动时收集容器内全部 `SqlComposeInterceptor` 并按 order 排序；`QueryEngine.getInstance()` 为静态单例（未初始化时调用会抛异常）。

### IQueryBuilder 方法

| 方法 | 说明 |
|------|------|
| `where()` | 进入 WHERE 子句构建 |
| `getOrderSupport()` / `getPageLimitSupport()` | `Optional` 包装的排序/分页子句 |
| `groupBy(SFunction)` | 分组字段 |
| `access(SBiConsumer, P)` / `op(SConsumer)` | 设置实体属性 / 对实体执行自定义操作 |
| `toSql()` / `toSqlWithParams()` | 导出 SQL（含参数），用于子查询 |
| `getEntity()` | 获取当前实体 |

### WHERE 子句（IWhereClause）

支持"子语句对象"与"扁平默认方法"两种写法，二者等价：

| 子语句 | 说明 | 扁平默认方法示例 |
|--------|------|------------------|
| `comparison()` | 比较运算 | `equal` / `notEqual` / `greaterThan` / `greaterThanOrEqual` / `lessThan` / `lessThanOrEqual` |
| `like()` | 模糊匹配 | `like` / `notLike` / `leftLike`(LLIKE) / `rightLike`(RLIKE) |
| `in()` | 集合运算 | `in` / `notIn` |
| `nullable()` | 空值判断 | `isNull` / `isNotNull` |
| `sub()` | 嵌套条件组 | `andInclude(Consumer)` / `orInclude(Consumer)` / `include(Consumer, connector)` |
| `logic()` | 逻辑连接符 | `and()` / `or()` |
| `subQuery()` | 子查询条件 | EXISTS / IN SUBQUERY 等 |

所有子语句与扁平方法均通过 `pour()` 返回 `IQueryBuilder` 继续链式调用。

### 排序与分页

```java
// 排序：orderBy(字段, OrderEnum) 或快捷 orderByAsc / orderByDesc
.getOrderSupport().ifPresent(o -> o.orderBy(User::getAge, OrderEnum.DESC));

// 分页：limit(offset, count) 或 pageOf(page, count)（页码从 1 开始）
.getPageLimitSupport().ifPresent(p -> p.limit(0L, 10L));
.getPageLimitSupport().ifPresent(p -> p.pageOf(2L, 10L));   // 等价 limit(10, 10)
```

### 结果获取（IQueryFetcher）

| 方法 | 返回 | 说明 |
|------|------|------|
| `fetch()` | `List<T>` | 无结果返回空列表 |
| `fetchOne()` | `T` | 无结果返回 null |
| `count()` | `Integer` | 总数统计 |

### 枚举定义

- **ContrastEnum（19 个）**：`EQUAL`、`NOT_EQUAL`、`GREATER`、`LESS`、`GREATER_EQUAL`、`LESS_EQUAL`、`IS_NULL`、`IS_NOT_NULL`、`LIKE`、`LLIKE`（左模糊）、`RLIKE`（右模糊）、`NOT_LIKE`、`IN`、`NOT_IN`、`EXISTS`、`NOT_EXISTS`、`IN_SUBQUERY`、`NOT_IN_SUBQUERY`
- **ConnectorEnum**：`AND` / `OR`
- **OrderEnum**：`ASC` / `DESC`，附 `getOrder(String)`（非 "desc" 一律返回 ASC）与 `getOrder(OrderEnum)`（返回 "asc"/"desc"）

## 二、注解驱动查询对象（QO）

### 注解一览

| 注解 | 位置 | 属性（默认值） | 说明 |
|------|------|----------------|------|
| `@QueryField` | 字段 | `index(-1)`、`connector(AND)`、`contrast(EQUAL)`、`ignoreCase(false)`、`ignoreNull(true)`、`customWhereProvider(ICustomWhereProvider)` | 查询条件定义，`@Repeatable`（配合 `@QueryFields` 可重复标注） |
| `@QueryMapping` | 字段 | `value("")` | 字段 → 数据库列名映射 |
| `@OrField` | 字段 | — | 与前一条件以 OR 连接（默认 AND） |
| `@QueryIndex` | 字段 | `index(1000)` | 条件在 WHERE 中的顺序，越小越靠前 |
| `@QueryOrderField` | 字段 | `mappedName("")`、`order(OrderConstants.ASC)` | 排序字段；字段值为 null 时跳过 |
| `@SelectSQL` | 类 | `value("")`、`dataSourceId("")` | 直接指定 SELECT，命中后不再自动生成、也不要求 `@Table`；`dataSourceId` 指定路由数据源（为空回退 `@Table.catalog`，边界见"使用注意事项"） |

列名解析优先级（`SqlUtils.getFieldNameWithMapping`）：**`@Column` > `@QueryMapping` > 驼峰转下划线**。最后一级按自研框架规则转下划线；jkit-sql-auto 的默认推导与之不完全一致，因此实体必须显式声明 `@Column(name)`，才能确保运行期 SQL 与建表列名一致。

### 查询条件类体系

```
IQueryCriteria（getSelectSQLInfo() → SelectInfoModel）
├── AbstractEntityCriteria        # 基于实体类元数据自动生成
│   └── DefaultEntityCriteria     # 直接用 new DefaultEntityCriteria(User.class)
├── AbstractResourceCriteria      # 从 classpath SQL 文件加载（UTF-8，全局缓存）
└── AbstractRemoteConfigQueryCriteria  # provider 中立的“远程配置读取 SQL”契约
```

> 具体配置源的实现（如从 Nacos 读取 SQL）不落在 sql 框架模块，由使用方模块（shared-pojo 的 `NacosConfigQueryCriteria`）继承 `AbstractRemoteConfigQueryCriteria` 落地，避免框架硬绑定中间件客户端。

实体元数据由 `EntityMetadataExtractor.pullFromClass()` 提取（`@Table` 表名 + 非 static/final/非 `@Transient` 字段，**含父类声明字段**），带类级缓存（`clearCache()` 可清除）。`pullFromClass` 要求实体必须有 `@Table`；`GenericMapper` 走的 `pullTableMetadata` 同样识别父类字段，且表名缺失 `@Table` 时按类名驼峰转下划线推导。

### 完整示例

```java
public class UserQuery extends DefaultEntityCriteria {

    public UserQuery() { super(User.class); }

    /** 用户名模糊，第 1 个条件 */
    @QueryIndex(index = 1)
    @QueryMapping("user_name")
    @QueryField(contrast = ContrastEnum.LIKE)
    private String nameLike;

    /** 状态 IN 查询，忽略空值 */
    @QueryIndex(index = 2)
    @QueryMapping("status")
    @QueryField(contrast = ContrastEnum.IN)
    private List<Integer> statusList;

    /** 创建时间范围（同一字段两个条件，@Repeatable） */
    @QueryIndex(index = 3)
    @QueryMapping("create_time")
    @QueryField(contrast = ContrastEnum.GREATER_EQUAL)
    @QueryField(contrast = ContrastEnum.LESS_EQUAL, index = 4)
    private Date startTime;

    /** 按创建时间倒序（字段值非 null 才生效） */
    @QueryOrderField(mappedName = "create_time", order = OrderConstants.DESC)
    private Boolean orderByCreateTime = true;
}
```

```java
// 执行查询
IPage page = new IPage() {
    @Override public long from() { return 0; }
    @Override public long number() { return 10; }
};

List<User> users = userMapper.queryByQO(query, page, User.class);   // page 传 null 表示不分页
Integer total   = userMapper.countByQO(query, User.class);
```

自定义 SQL 条件（如调用数据库函数）：

```java
@Component
public class AgeRangeProvider implements ICustomWhereProvider<Integer> {
    @Override
    public String getConditionSql(Integer value) {
        return "TIMESTAMPDIFF(YEAR, birthday, CURDATE()) >= " + value;   // 注意入参需自行防注入
    }
}

// @QueryField(customWhereProvider = AgeRangeProvider.class)
```

## 三、Mapper 增强

### IFrameworkMapper

业务 Mapper 统一继承：

```java
@Repository
public interface UserMapper extends IFrameworkMapper<User, Long> {
    // 可继续声明自定义 SQL 方法（@Select / @SelectProvider）
}
```

继承的能力：`GenericMapper`（自研通用 CRUD，基于 `@Table`/`@Column`/`@Id`/`@Transient` 元数据生成 SQL）、`SmartQueryMapper`（条件查询）：

| 方法 | 说明 |
|------|------|
| `insert(entity)` / `insertSelective(entity)` | 单条插入，后置方法跳过 null 字段 |
| `insertList(records)` | 批量插入，按方言容量上限自动分批（非原子，写路径需调用方事务） |
| `selectByPrimaryKey(id)` / `selectByIdList(idList)` | 按主键查询，后者按 IN 上限自动分批 |
| `select(entity)` / `selectCount(entity)` | 按非空、非空串字段等值查询与计数（全空查全表） |
| `updateByPrimaryKey(entity)` / `updateByPrimaryKeySelective(entity)` | 按主键全字段/非空字段更新 |
| `updateByPrimaryKeyList(records)` / `updateByPrimaryKeySelectiveList(records)` | 按主键批量全字段/非空字段更新：JDBC BATCH 会话逐行复用单条更新语句，每 1000 行 flush 一次（非原子，事务内参与当前事务） |
| `deleteByPrimaryKey(id)` / `delete(entity)` / `deleteByIdList(idList)` | 按主键、条件、主键列表删除（条件删除同样跳过空串，全空等价删全表） |
| `queryByQO(qo, page, entityClass)` | 条件 + 分页查询 |
| `queryByQO(context, qo, page, entityClass)` | 指定 SQL 上下文 |
| `countByQO(qo, entityClass)` | 条件计数（返回 `Integer`） |
| `query()` | 直接获得 `IQueryBuilder`（DSL 入口），实体类型由 Mapper 泛型推导，无需传参 |

```java
// 无需传实体类型或实体对象
List<User> users = userMapper.query().where()
    .equal(User::getStatus, 1).pour().fetch();
```

> **启动期绑定与校验**：启动类标注 `@SqlEntityScan(basePackages = "com.tbs.xxx.entity")` 后，除预热实体元数据与 SELECT 片段外，框架还会在启动期枚举所有 `IFrameworkMapper` Bean，解析其泛型实体类型并建立 Mapper→实体绑定；实体未落在扫描包内的 Mapper 只输出告警并跳过启动期预热，运行期按需惰性加载元数据，不中断启动；仅泛型实体无法解析的 Mapper 会汇总报错、中断启动。未标注该注解时不执行启动期绑定校验，`query()` 会按 Mapper 接口泛型惰性解析并缓存，行为与原先传参一致。旧入口 `query(Xxx.class)` / `query(new Xxx())` 保留但已标记废弃。

#### GenericMapper 的四库兼容策略

| 能力 | 策略 |
|------|------|
| 单行 INSERT/UPDATE/DELETE | 四库语法一致，无分支 |
| 批量 UPDATE | JDBC BATCH 执行器逐行复用单条更新语句，无 SQL 参数上限墙，flush 片大小控内存 |
| 批量 INSERT | `IInsertExtractor` 分支：标准多行 `VALUES`（MySQL/PG/SQL Server）与 Oracle 的 `INSERT ALL` |
| 容量上限 | 按方言声明：SQL Server 1000 行 / 2100 参数，Oracle 500 行 / 999 参数，超限自动分批 |
| IN 列表 | 统一按 1000 项分批（Oracle 的 ORA-01795 硬限制） |
| 主键 | 应用侧雪花生成，不开 `useGeneratedKeys`，插入后实体上直接可取 |

> 实体主键统一使用 `@SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)`，不再使用 `@GeneratedValue`。雪花 Long 由 web 模块的 `JacksonCustomConfig` 全局序列化为字符串，前端无精度风险。

#### GenericMapper 的语义约定

| 约定 | 说明 |
|------|------|
| 条件字段 | `select` / `selectCount` / `delete` 只拼非 null、非空串、非集合/数组的字段；全空即无 WHERE 全表 |
| 选择性写入 | `insertSelective` / `updateByPrimaryKeySelective` 只跳过 null，空串会被写入 |
| 单批方法 | `insertBatch` / `selectByIdListBatch` / `deleteByIdListBatch` 仅供分批方法内部调用，传空集合直接断言中断 |
| 批量更新校验 | `updateByPrimaryKeyList` / `updateByPrimaryKeySelectiveList`：空列表返回 0；逐条主键判空（带下标）；同批重复主键断言中断 |
| 批量更新事务 | 存在 Spring 事务时参与当前事务；无事务时逐 flush 片提交（非原子），需整体回滚由调用方开事务 |
| UPDATE 主键列 | 单条与批量更新均不 SET 主键列，主键仅用于 WHERE 定位；`updateByPrimaryKeySelective` 除主键外无任何非空字段时断言中断 |
| 批量插入同类型 | `insertList` 同批实体类型必须一致，异构实体断言中断 |
| 默认 fetchSize | `tbs.sql.default-fetch-size`（默认 1000）在用户未显式设置 `mybatis.configuration.default-fetch-size` 时写入，消除 Oracle 驱动默认 10 行/往返 |
| 分批原子性 | `insertList` / `deleteByIdList` 分批执行；需整体回滚时由调用方开事务，明确容忍部分成功的批量写入（日志/埋点）可不开，但需在写入处注释说明理由 |
| 结果映射 | SELECT 统一带 `列名 AS 属性名` 别名，`@Column` 与属性名不一致也能映射 |
| 逻辑删除 | `@LogicDeleteEntity` 实体不得用 `select` / `selectCount` / `delete`（不注入 flag 过滤），读写走 QueryEngine |

### IRawSqlSelectMapper

框架内部执行的最终出口，也可直接注入使用（结果统一为 `Map`）：

```java
@Resource
private IRawSqlSelectMapper rawSqlSelectMapper;

List<Map<String, Object>> rows = rawSqlSelectMapper.fetch(sql, params);
Integer count = rawSqlSelectMapper.count(sql, params);
```

## 四、字段自动填充

MyBatis 插件 `SqlAutoFillInterceptor`，拦截 `Executor#update` 获取 SQL 类型（INSERT/UPDATE），在 SQL 生成前回填参数对象字段值（仅 INSERT/UPDATE 触发，SELECT/DELETE 跳过）。

| 注解 | 说明 |
|------|------|
| `@SqlAutoValue` | `value`（Provider 类）、`insertOnly(false)`（仅 INSERT 填充）、`fillWhenNull(true)`（仅值为 null 时填充） |
| `@AutoSetDate` | 等价于 `@SqlAutoValue(value = DateValueAutoProvider.class)`，无额外属性 |

内置 Provider：

| Provider | 支持类型 | 行为 |
|----------|----------|------|
| `DateValueAutoProvider` | `Date`、`LocalDateTime` | 值为 null 时填当前时间 |
| `IdAutoProvider` | `Long`、`String` | 经 `UuidUtil` 生成雪花 ID（Long）或 UUID 字符串 |

```java
@Table(name = "sys_demo")
public class Demo {

    @Id
    @SqlAutoValue(value = IdAutoProvider.class, insertOnly = true)  // 仅新增生成
    private Long id;

    @AutoSetDate                                                    // 创建时间（Date/LocalDateTime 皆可）
    private Date createTime;

    @SqlAutoValue(value = DateValueAutoProvider.class)              // 新增与更新都刷新
    private LocalDateTime updateTime;
}
```

实现细节：字段扫描递归父类并缓存；Provider 实例双重检查锁缓存；支持 MyBatis `Map` 入参（集合/数组递归下钻，按对象身份去重）；**填充抛异常时直接中断本次写入**（以 `sql.autofill.field.failed` 报错），不会降级为告警日志而插入主键为 null 的脏数据。

> 注意：`SqlAutoFillInterceptor` 在 `SqlAutoConfiguration` 中**无条件注册**（无开关配置），引入 `sql-impl` 后自动装配即生效。

## 五、拦截器与日志

| 组件 | 用途 |
|------|------|
| `SqlComposeInterceptor` | WHERE 条件树改写（`intercept(WhereCompose, ISqlBuildContext)`，`Ordered` 排序）。典型用法：数据权限、租户隔离、逻辑删除（shared 模块的 `SqlLogicDeleteIntercepter` 即为其实现） |
| `SqlExecutionLogInterceptor` | JDBC 执行期 SQL 观测：SQL、耗时与慢 SQL 告警（经 `onExecutionCompleted` 回调输出，见第六节） |

自定义拦截器示例：

```java
@Component
public class TenantInterceptor implements SqlComposeInterceptor {

    @Override
    public WhereCompose intercept(WhereCompose compose, ISqlBuildContext context) {
        // 在条件树上追加 tenant_id 条件
        return compose;
    }

    @Override
    public int getOrder() { return 0; }   // 值越小越先执行
}
```

## 六、DataSource 装饰与 JDBC 执行拦截

在 JDBC 执行层对**全部经过数据源的流量**（含绕过 MyBatis 的 Quartz、批量任务等原生 JDBC 调用）提供执行前拦截扩展点，与其余三层拦截并存各司其职：

| 层次 | 组件 | 职责 |
|------|------|------|
| 构建期 | `SqlComposeInterceptor` | WHERE 条件树改写（数据权限/逻辑删除） |
| MyBatis 执行期 | `SqlAutoFillInterceptor` | Executor 层参数回填 |
| **JDBC 执行期** | DataSource 装饰器（`TbsDataSourceDecorator`） | 全量 JDBC 流量的执行阻断/放行、连接获取拦截 |
| **JDBC 观测** | `SqlExecutionLogInterceptor` | SQL 日志、执行耗时与慢 SQL 告警（替代原 p6spy 驱动代理） |

### 启用

```yaml
tbs:
  sql:
    enable-datasource-intercept: false        # DataSource 装饰总开关，默认关闭
    log-sql: true                             # 全量 SQL 执行日志（INFO），默认 true
    slow-sql-threshold-millis: 2000           # 慢 SQL 告警阈值（毫秒），达到即 WARN
    exclude-sql: []                           # SQL 排除前缀列表，命中即跳过观测与拦截器链
    enable-full-table-update-block: false     # 内置全表 UPDATE/DELETE 防护拦截器开关，默认关闭
```

开启后，容器内的数据源 Bean 被 `DataSourceDecorationPostProcessor` 装饰为 `TbsDataSourceDecorator`
（唯一候选直接装饰；多候选时仅装饰标注 `@Primary` 的；多候选且无 Primary 则跳过并告警）。
此后每次 `getConnection` 均经连接级裁决，每个 Statement 的 execute 系方法均经执行级裁决。
装饰器只承担拦截与观测职责，不承担数据源路由；多数据源路由见"多数据源路由"章节。

### 自定义拦截器（SPI）

```java
@Component
public class DangerousDdlInterceptor implements JdbcExecutionInterceptor {

    @Override
    public InterceptVerdict interceptConnection(JdbcConnectionContext context) {
        // 连接获取阶段钩子（仅拦截，不做数据源路由）
        return InterceptVerdict.allow();
    }

    @Override
    public InterceptVerdict interceptExecution(JdbcExecuteContext context) {
        if (context.getCommandKind() == SqlCommandKind.DDL) {
            return InterceptVerdict.deny("datasource.intercept.ddl.forbidden");
        }
        return InterceptVerdict.allow();
    }

    @Override
    public int getOrder() { return 0; }   // 值越小越先执行
}
```

要点：

- 注册为 Spring Bean 即生效，按 `getOrder()` 升序链式调用，首个拒绝立即短路
- 拒绝只需返回 `InterceptVerdict.deny(i18nKey, params...)`，框架统一经 `AssertUtil` 抛 i18n 异常（`messages-sql.properties` / `messages-sql_en_US.properties`）
- 内置参考实现 `FullTableUpdateBlockInterceptor`（`enable-full-table-update-block=true` 启用）：拒绝无 WHERE 的 UPDATE / DELETE

### 替换数据源装饰器

- 数据源包装逻辑由 `IDatasourceProxyDecorator`（`sql-api`）承载，多个装饰器 Bean 按 `@Order` 顺序串联，前一个输出作为下一个输入；返回 `null` 视为配置错误直接失败
- 容器未提供任何装饰器时自动注册内置的 `TbsDataSourceDecorator`（保留 JDBC 拦截与观测）；自定义装饰器 Bean 存在时默认实现自动让位（`@ConditionalOnMissingBean`）
- 装饰器入参可能是携带 Bean 名称的 `DataSourceDecorationPostProcessor.NamedDataSource`，可用 `getBeanName()` 取目标 Bean 名；解包真实目标走 `DelegatingDataSource#getTargetDataSource()`

### 能力边界（重要）

1. **仅见 SQL 文本**：上下文只含最终 SQL（含 `?` 占位符），不捕获 PreparedStatement 参数值
2. **不改写 SQL**：拦截器只能裁决放行/拒绝，框架不提供 SQL 改写能力
3. **拦截器不做路由**：连接级钩子仅作拦截点；数据源路由由独立的 `sql-routing-impl` 路由数据源完成，拦截器不参与
4. **覆盖全部 JDBC 流量**：含框架自身语句（连接池健康检查等），误伤时用 `tbs.sql.exclude-sql` 前缀排除
5. **排除规则前置短路**：命中的 SQL 跳过整个拦截器链，亦是性能保护
6. **固有开销**：Connection 使用手写包装类逐方法委托，Statement 增加一层 JDK 动态代理；无拦截器时仅此开销
7. **批量执行**：`executeBatch` 按 `addBatch` 记录的 SQL 逐条裁决；无记录且有预编译 SQL 时按预编译 SQL 裁决
8. **多数据源**：装饰目标仍只取唯一候选或 `@Primary`（多候选且无 Primary 时跳过装饰并告警），不会误伤次要数据源；路由模块将唯一默认数据源包装为延迟连接代理 + 路由数据源后再由装饰器包外层
9. **观测与裁决分离**：SQL 日志、耗时与慢 SQL 告警由 `onExecutionCompleted` 回调承担，裁决拦截器无须实现观测逻辑

## 七、数据库方言

框架通过 `SqlDialect`（八个 Extractor：Select / Where / Order / Group / Limit / Insert / Update / Delete）抽象数据库差异：

| 方言模块 | 方言 | 分页实现 |
|----------|------|----------|
| `sql-mysql-impl` | `MysqlDialect` | `MysqlLimitExtractor`（LIMIT） |
| `sql-oracle-impl` | `OracleDialect` | `OracleLimitExtractor`（ROWNUM 嵌套） |
| `sql-postgresql-impl` | `PostgreSqlDialect` | `PostgreSqlLimitExtractor` |
| `sql-sqlserver-impl` | `SqlServerDialect` | `SqlServerLimitExtractor`（OFFSET/FETCH） |

除分页外，SELECT/WHERE/ORDER/GROUP 由 `dialect/extractor/` 下的 `Common*Extractor` 统一处理（WHERE 提取器按方言名构造以适配标识符引用差异）。批量 INSERT 只在 Oracle 上有语法差异（`INSERT ALL`），SQL Server 仅收紧容量上限，两者各自覆写 `getInsertExtractor()`。**所有语句的 SQL 生成一律经当前数据源方言的提取器产出（统一管线）**：无方言差异的 SELECT/WHERE/ORDER/GROUP/UPDATE/DELETE 由 `Common*Extractor` 统一提供、各方言默认复用不覆写（UPDATE/DELETE 语法四库一致，仅留 `getUpdateExtractor()`/`getDeleteExtractor()` 与按库覆写的扩展位）；只有出现库间差异（如分页、批量 INSERT）才引入方言专有实现。扩展新数据库：新建独立方言模块（如 `sql-xxx-impl`，依赖 `sql-impl`），实现 `SqlDialect` + 差异 Extractor，注册一个 `SqlDialectProvider` Bean（提供方言名、方言实例与配套 `ISqlAssembler`），参照 `MysqlDialectAutoConfiguration` 编写 `@AutoConfiguration` 配置类并在 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 登记。

## 多数据源路由（`sql-routing-impl`）

独立功能包，开关 `tbs.sql.routing.enable`（默认 `false`）。开启后保留 Spring Boot 自动装配的 `spring.datasource` 作为核心默认主库（仍是容器唯一 `DataSource` Bean），通过 `BeanPostProcessor` 将 `dataSource` 单例包装为 `LazyConnectionDataSourceProxy` → `RoutingDataSource`，再交由 `TbsDataSourceDecorator` 包外层做拦截观测；不注册额外 `DataSource` BeanDefinition，MyBatis 仍为单 `SqlSessionFactory`、单默认事务管理器，`jkit-sql-auto` 启动期自动建表经该路由数据源默认落主库（副库表结构由迁移脚本维护）。

### 1. 数据源标识来源（无 `@DS` 注解）

- 实体：`@Table(name = "report_record", catalog = "report")`，或类级自定义查询 `@SelectSQL(value = "SELECT ...", dataSourceId = "report")`；
- `@Table.catalog` / `@SelectSQL.dataSourceId` 为空或空白表示默认主库；`catalog` 仅用于选源，不拼入 SQL/DDL；
- Mapper 调用由 `MapperRoutingBeanPostProcessor` 按 Mapper 泛型实体解析源标识并显式绑定 `SqlSourceContext`（含 default 方法、DSL、`FetchMapper`、`BatchUpdateExecutor` 取数执行），调用结束恢复；同一实体类只能属于一个数据源。

### 2. 配置注入副源

```yaml
tbs:
  sql:
    routing:
      enable: true
      default-dialect: mysql                 # 可选，覆盖 tbs.sql.default-dialect
      sources:
        report:
          dialect: mysql                     # 可选，缺省回退默认方言
          url: jdbc:mysql://${REPORT_DB_HOST:127.0.0.1}:3306/report_db?serverTimezone=Asia/Shanghai&characterEncoding=UTF-8
          username: ${REPORT_DB_USERNAME:root}
          password: ${REPORT_DB_PASSWORD:123456}
          driver-class-name: com.mysql.cj.jdbc.Driver
          hikari:
            pool-name: report-pool
            minimum-idle: 2
            maximum-pool-size: 10
            connection-timeout: 5000
            idle-timeout: 600000
            max-lifetime: 1800000
            connection-test-query: SELECT 1
```

副库连接池由路由包创建并由 `RoutingDataSourceRegistry`（`DisposableBean`）统一关闭，不注册为 `DataSource` Bean。保留标识 `default` 不能作为副源 key；配置与 Bean 注册不允许重复 sourceId。

### 3. Bean 注入副源

```java
@Bean
RoutingDataSourceRegistration reportSource() {
    return RoutingDataSourceRegistration.builder("report")
        .dialect("mysql")
        .dataSource(() -> {
            HikariConfig config = new HikariConfig();
            config.setJdbcUrl(...);
            config.setUsername(...);
            config.setPassword(...);
            config.setPoolName("report-pool");
            return new HikariDataSource(config);
        })
        .build();
}
```

`RoutingDataSourceRegistration` 是普通注册描述 Bean（非 `DataSource`），支持自定义连接池创建逻辑；数据库驱动依赖需自行引入。

### 4. 方言与启动校验

- `RoutingSqlSourceDialectMapping` 合并路由源 `dialect` 与基座 `tbs.sql.datasource-dialects` / `tbs.sql.default-dialect`；多方言模块可同时引入，按数据源标识选中对应 `SqlDialectProvider` 的方言与组装器；
- 启动期校验：容器只能存在默认 `dataSource` 一个 `DataSource` Bean 且必须已被路由数据源包装；默认源及所有注册副源的方言必须能解析（多方言并存未配映射时启动失败）；未知源运行时以 i18n 错误快速失败。

### 5. 事务语义

- 默认 `@Transactional` 事务开启阶段由 `LazyConnectionDataSourceProxy` 延迟物理取连接；进入 Mapper 路由包装器绑定源标识后，首次 SQL 执行才真正获取对应数据源连接；
- 同一事务内首次物化连接后，后续 Mapper 请求不同数据源会通过 `RoutingTransactionSourceGuard` + i18n 错误 `sql.routing.transaction.source-mismatch` 快速失败；不支持跨源事务与跨源 JOIN；
- 路由源使用自定义隔离级别时可能在 Mapper 包装前物化连接，非默认源会以跨源错误快速失败，保持默认事务配置使用。

### 6. 观测与排查

- 关键日志均为 DEBUG：`EntityMetadataExtractor`（源标识解析）、`SqlSourceContext`（上下文绑定/恢复）、`RoutingDataSource`（连接路由选择）、`MapperRoutingBeanPostProcessor`（Mapper 路由上下文）、`RoutingDataSourceRegistry`（连接池创建/关闭）、`SqlDialectResolver`（方言解析）、`QueryEngine`/`FetchMapper`（方言与 SQL 组装）；开启 `logging.level.com.tbs.sql: debug` 即可观察完整路由链路。`jkit.sql.auto.*` 只同步默认主库表结构，副库 DDL 由迁移脚本维护。

### 7. 多线程与异步

- 路由上下文基于 `ThreadLocal`，不会自动透传到线程池/`@Async` 线程；Mapper 调用与 DSL 查询的源标识优先由实体元数据（`@Table.catalog` / `@SelectSQL.dataSourceId`）解析，不依赖调用线程的残留上下文；
- `EntityQueryBuilder` 在构建时捕获数据源标识，在 `fetch`/`fetchOne`/`count`/`toSql`/`toSqlWithParams` 执行时显式绑定并恢复上下文，因此线程 A 构建 builder、线程 B 执行查询仍按实体绑定源路由；
- 无法由实体元数据表达的编程式上下文（如资源 SQL 无 `dataSourceId`）需要跨线程传递时，使用 `SqlSourceContext.wrap(Runnable/Supplier/Callable)` 捕获并在目标线程恢复；
- 事务绑定在线程上，异步线程执行查询会使用独立连接，不参与调用线程事务，也不受调用线程跨源保护约束，需要自行控制事务边界；
- `EntityQueryBuilder` 本身及 `QueryEngine` 缓存的实体模板不是并发可复用对象，不要多线程并发修改同一 builder；应在构建完成后通过线程池/`CompletableFuture` 正常发布，再在目标线程执行取数。

## 八、编程式事务

`TransactionUtil`（单例，构造时注入 `PlatformTransactionManager`）：

```java
TransactionUtil.getInstance().executeTransaction(() -> {
    userMapper.insertSelective(user);
    logMapper.insertSelective(log);
});

// 指定传播行为
TransactionUtil.getInstance().executeTransaction(
    TransactionDefinition.PROPAGATION_REQUIRES_NEW, () -> { /* ... */ });
```

异常自动回滚后重新抛出（`TransactionSystemException` / `TransactionException` 原样，其他包装为 `FormattedRuntimeException`）。声明式场景请直接用 `@Transactional`（`SqlAutoConfiguration` 已开启事务管理）。

## 配置说明

```yaml
tbs:
  sql:
    enable-datasource-intercept: false        # DataSource 装饰与 JDBC 执行拦截总开关，默认 false
    log-sql: true                             # 全量 SQL 执行日志（INFO），默认 true；生产可置 false
    slow-sql-threshold-millis: 2000           # 慢 SQL 告警阈值（毫秒），达到即 WARN，默认 2000
    exclude-sql: []                           # SQL 排除前缀列表（忽略大小写），命中即跳过观测与拦截器链
    enable-full-table-update-block: false     # 内置全表 UPDATE/DELETE 防护拦截器开关，默认 false
    default-dialect: mysql                    # 默认数据源方言名；多方言并存时必填，单方言实现可省略
    datasource-dialects:
      report: oracle                          # sourceId=report 的实体查询使用 oracle 方言
```

> **WHERE 条件值一律参数绑定**：不存在"把值内联成字面量"的开关。历史上曾有 `tbs.sql.use-raw-value`，但其内联分支依赖的
> 值转换器列表从未被加载（开启即 NPE），且全仓无一处配置，已连同 `IValueConverter` SPI（含两个默认实现与
> `IWhereExtractor#getValueConverters()`）、`@SecretField` 标记、`WhereInfo.useSafe` 豁免链一并下架；存量 yml 里若还写着
> 这个键，绑定阶段会直接忽略（不报错也不生效）。

> **组装器不可通过配置切换**：原 `tbs.sql.sql-assembler-type` 配置项无任何读取点，已作为僵尸配置从 `SqlProperty` 移除（存量 yml 里若还写着它，绑定阶段会直接忽略，不报错也不生效）。
> 实际生效的组装器由各方言自动配置类通过 `SqlDialectProvider` **固定提供**：MySQL / PostgreSQL 用 `DefaultSqlAssembler`，Oracle 用 `OracleAssembler`、
> SQL Server 用 `SqlServerAssembler`（后两者 `extends CommonAssembler`，仅覆写 `getDefaultOrderSql()` 提供分页必需的默认排序列）。
> 如需自定义方言/组装器逻辑，请注册自定义 `SqlDialectProvider` Bean（或自定义 `SqlSourceDialectMapping`/配置方言映射），不要再单独注册裸的 `SqlDialect`/`ISqlAssembler` Bean；方言模块只注册 Provider，由 `SqlDialectRegistry` 统一收集，多方言模块可同时引入。

## 扩展开发

### 自定义排序策略

```java
@Component(OrderConstants.ORDERED_MODEL)
public class MyOrder implements IQueryOrderBy {
    @Override
    public OrderEnum orderBy(Object target, Field field, String mappedName) {
        return OrderEnum.DESC;   // 返回 null 表示不应用排序
    }
}
```

内置三种：`AscStaticOrder`（Bean 名 `ASC_ORDER_BEAN`）、`DescStaticOrder`（`DESC_ORDER_BEAN`）、`OrderedModelOrderImpl`（`ORDERED_MODEL`，按 `OrderedModel` 值动态决定方向）。`@QueryOrderField(order = ...)` 填的就是这些 **Bean 名称字符串**（`OrderConstants` 常量）。

### 自定义自动填充 Provider

```java
public class TenantIdProvider implements IAutoValueProvider {
    @Override
    public Object getValue(Object target, Field field) { return TenantContext.getTenantId(); }

    @Override
    public boolean support(Class<?> type, Object oldValue) { return String.class.equals(type); }
}
// 使用：@SqlAutoValue(value = TenantIdProvider.class, insertOnly = true)
```

### 自定义 SQL 组装器 / 方言

自定义方言推荐注册 `SqlDialectProvider` Bean（实现 `dialectName()`、`dialect()`、`assembler()`），由基座 `SqlDialectRegistry` 按名称统一管理；多方言同时存在时通过 `tbs.sql.default-dialect` 与 `tbs.sql.datasource-dialects`（或路由源配置的 `dialect`）指定映射。另需留意 Oracle / SQL Server 的默认组装器各自覆写了 `getDefaultOrderSql()`，自定义时需自行保留分页所需的默认排序列。

### 清除元数据缓存

实体结构变更后（运行期动态修改），调用 `EntityMetadataExtractor.clearCache(Class)` 或 `clearCache()`。

## 使用注意事项

1. **必须引入一个方言模块**：`sql-impl` 提供引擎但不含方言实现；`SqlDialectProvider` 来自方言模块（`sql-mysql-impl` 等）的自动配置，缺失会导致 `SqlDialectRegistry` 无可用实现而启动/运行期断言失败
2. **自动填充无开关**：`SqlAutoFillInterceptor` 无条件注册，实体标注 `@SqlAutoValue`/`@AutoSetDate` 即生效（不存在 `tbs.sql.enable-auto-fill-value-interceptor` 配置项）
3. **`@SelectSQL` 只写在类上，且 SQL 内不得自带 WHERE**：`EntityMetadataExtractor.pullFromClass()` 读取类级注解，命中后只回填 `rawSql` 并跳过 `@Table` 与字段清单解析；装配器仍会在其后追加 WHERE / GROUP BY / ORDER BY / LIMIT，逻辑删除与数据权限拦截器产生的条件也会拼到该 SQL 尾部——JOIN 查询里没这个列或列名有歧义时直接报错；列投影（include/exclude）对自定义 SQL 无效；注解写在父类对子类不生效
4. **列名解析优先级为 `@Column` > `@QueryMapping` > 驼峰转下划线**：前两者都不声明时按驼峰转下划线兜底；实体必须显式声明 `@Column(name)`，保证运行期列名与建表列名一致
5. **SQL 观测默认开启**：`tbs.sql.log-sql=true` 时全量 SQL 以 INFO 输出；慢 SQL 与执行失败始终 WARN，阈值由 `slow-sql-threshold-millis` 控制
6. **组装器由方言硬编码、无配置项**：`tbs.sql.sql-assembler-type` 已删除（无读取点的僵尸配置）；Oracle/SQL Server 各用方言专用实现，自定义须注册带 `@Primary` 的 `ISqlAssembler` Bean，详见"配置说明"
7. **`@QueryOrderField` 字段值须非 null**：值为 null 的排序字段会被跳过；`mappedName` 为空同样跳过
8. **实体必须有 `@Table`**：`EntityMetadataExtractor.pullFromClass()` 对缺少 `@Table` 的类直接断言失败（使用 `@SelectSQL` 或资源 SQL 的查询对象不受此限）
9. **`QueryEngine.getInstance()` 依赖启动顺序**：静态单例在 `startUp()` 中赋值，过早调用（如其他 `IStartup` 先于本模块执行）会抛"QueryEngine尚未初始化"
10. **`count()` 返回 `Integer`**：超大数据量计数注意溢出
11. **`ICustomWhereProvider` 需自行防注入**：返回的 SQL 片段直接拼接进 WHERE
12. **DataSource 装饰默认关闭**：`tbs.sql.enable-datasource-intercept` 默认 `false`；开启后仅装饰主数据源（唯一候选或标注 `@Primary` 的 Bean），多候选且无 Primary 时跳过装饰并告警；多数据源路由由 `sql-routing-impl` 独立实现，开关 `tbs.sql.routing.enable` 默认 `false`
13. **JDBC 执行拦截不拿参数值、不改写 SQL**：拦截上下文仅含 SQL 文本与命令类型推断，SQL 观测（日志/耗时/慢 SQL）经 `onExecutionCompleted` 回调输出
14. **排除规则建议显式配置**：装饰覆盖全部 JDBC 流量，连接池健康检查、批量任务框架自身语句等应通过 `tbs.sql.exclude-sql` 前缀排除（排除同时作用于观测与裁决）
15. **`map-underscore-to-camel-case` 必须为 true**：框架生成的 SQL 带属性名别名，不依赖它；手写 `@Select` 没有别名，靠它把下划线列名映射回驼峰属性。`SqlAutoConfiguration` 在启动期断言，漏配会直接启动失败
16. **`@Table` 只写在最终实体上**：父类字段会进入 SELECT/INSERT 列，但 `Entity::getXxx` 只能引用实体自身声明的字段（`LambdaUtil` 用 `getDeclaredField` 查找），继承字段可用于读写，**不可用于条件与排序**
17. **不存在"条件值内联"开关**：`CommonWhereExtractor` 对所有单值与 IN 集合条件只生成 `#{_prs.param_n}` 占位符，取值永不拼入 SQL 文本（日志里的语句因而也不含业务敏感值）；原 `tbs.sql.use-raw-value` 已随内联分支一同下架

## 许可证

本项目采用 Apache License 2.0 许可证，详情请参阅 [LICENSE](../LICENSE) 文件。

---

**最后更新**: 2026年11月
**版本**: 1.0-SNAPSHOT
