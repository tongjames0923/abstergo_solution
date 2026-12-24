# 07 - Code Review 检查清单

> 用途：提交合并请求（MR）前自检 + 评审人逐项核查。条目分三级：
> - **[必须]** 不通过即打回；
> - **[禁止]** 出现即打回；
> - **[建议]** 评审中提出，视情况采纳。
>
> AI 辅助评审时：按本清单逐项输出「通过 / 不通过 / 不适用 + 证据（文件/行号）」。

## 7.1 全局通用

| 级别 | 检查项 |
|------|--------|
| [必须] | 变更范围与需求一致，无夹带无关改动 |
| [禁止] | AI 主动执行编译/构建/lint：后端 `mvn compile`、前端 `npm run lint`、Go 侧 `go build ./...` 等一律由用户自行决定是否执行；**仅用户明确要求时 AI 才可运行**并如实报告结果（总纲「AI 辅助开发使用说明」5） |
| [必须] | 静态校验完成：对照本清单逐项核查并给出结论（断言写法、i18n、注释、分包、契约兼容） |
| [必须] | 新增功能已实机自测（核心路径 + 至少一个错误分支）——**由开发者本人完成，AI 不代为验证也不得声称已验证** |
| [禁止] | 提交密钥、密码、token 等敏感信息（含配置文件、日志、注释） |
| [禁止] | 提交构建产物（target/、dist/、node_modules/）、IDE 本地文件 |
| [禁止] | 遗留调试代码：`System.out.println`、断点注释、前端 `debugger`/新增 `console.log` |
| [禁止] | AI 主动新增测试代码：JUnit 单元测试/集成测试、前端 jest 测试、自检类与断言式 demo 文件（仅用户明确要求时才写） |
| [必须] | 方案按 `/ponytail` 阶梯收敛（YAGNI / 复用已有 / 最少文件 / 根因修复）：无未要求的抽象、无新增可避免依赖；其「可运行自检」要求让位于总纲「不主动写测试」，不以自检代码替代文档化检查项（总纲 AI 辅助开发说明 7） |
| [禁止] | AI 交付结论中出现「已启动验证/已联调通过/已实测五档」等运行期验证描述，或以测试/自检代码替代文档化的检查项 |
| [建议] | 提交信息说明动机与影响面；大改动拆分多个语义独立提交 |

## 7.2 后端 - 语言、注释与包结构

| 级别 | 检查项 |
|------|--------|
| [必须] | 代码使用 Java（项目已全面 Java 化，禁止新增 Kotlin 代码与 Kotlin 依赖） |
| [必须] | 类与公共方法有块注释：功能说明 + `@param`/`@return`，含 `@author` |
| [必须] | 字段含义不直观时有块注释；枚举值/状态值注释 `@see` 对应枚举 |
| [必须] | 枚举编码（code）非必要不重新编号：删除枚举值后其 code 跳过空置不复用，新增值不占用空号（03 分册 3.7） |
| [必须] | 新增类落入职责匹配的包；新建模块按 02 分册 2.1.2 标准包结构与分包粒度分包（总纲铁律 12） |
| [必须] | Hutool 字符串/集合/Bean/Spring/日期能力统一使用 `com.tbs.common.util` 下项目封装，禁止直接 import `cn.hutool.**` 对应原始类（总纲铁律 16 / 02 分册 2.7） |
| [禁止] | 对外方法签名、返回值或 DTO 字段出现 Hutool 特有类型（`DateTime`、`DateUnit`、`DateField`、`DatePattern` 等）；日期时间须用 JDK `Date`/`LocalDateTime`/`LocalDate`/`long`/`String` |
| [禁止] | 行尾注释；为显而易见的代码写注释 |
| [禁止] | 包内类 ≥ 15 且存在多个职责聚类仍平铺不拆；新建无语义的单类包 |
| [建议] | 子包类数 ≥ 3、包层级 ≤ 3（annotation/exception 等天然单一职责小包除外）；包名全小写单词、语义化 |
| [建议] | 命名表意（Property/Config/EnableTbs/IXxxService/XxxForm/XxxVO/XxxEntity/XxxFlagEnum 符合 01 分册命名表） |

## 7.3 后端 - 断言、异常与 i18n（最高频打回点）

| 级别 | 检查项 |
|------|--------|
| [必须] | 所有业务校验使用 `AssertUtil.{断言}(条件).i18n("key").errorLevel(...).throwIt()` |
| [必须] | 新 i18n key 同时写入模块 `messages-{module}.properties` 中英文两份 |
| [必须] | 断言错误级别语义正确（USER_INPUT_ERROR / BUSINESS_LOGIC_ERROR / SYSTEM_ERROR / CRITICAL_SYSTEM_ERROR） |
| [禁止] | `.message(...)`、`.message(I18nUtil.get(key))` 组合 |
| [禁止] | 直接 `throw new FormattedRuntimeException/RuntimeException` |
| [禁止] | 代码中拼接中文/英文字面量作为用户可见消息 |
| [建议] | 带占位符的 key 使用 `.params(...)` 传参，文案占位 `{0}`/`{1}` |
| [必须] | 有返回值的方法/表达式中用 `AssertUtil.throwError(...)` 包装异常后，须显式 `throw`/`return` 作为终止语句；`throwError` 返回 void，编译器不视其为终止，否则报「缺少返回语句」或「变量可能尚未初始化」 |

## 7.4 后端 - 实体与数据访问

| 级别 | 检查项 |
|------|--------|
| [必须] | 实体实现 `IBaseEntity<Long>`，`serialVersionUID` 声明，Lombok 三注解齐全 |
| [必须] | 显式 `@Column` 蛇形映射；索引**只通过实体 `@Table(indexes=...)` 注解声明**，建表脚本按注解同步 |
| [必须] | 每条新增/变更索引都能指出**至少一处切实使用它的查询**（文件 + 方法/SQL），且实体 `@Table(indexes=...)` 与 `etc/sql_file/` 两边索引一一对应（总纲铁律 15 / 03 分册 3.3.4） |
| [必须] | 状态类字段（flag/type/status）保留单列索引（如 `idx_flag`），与业务联合索引并存不算重复；小表不豁免，同样按访问路径建索引（03 分册 3.3.4） |
| [必须] | 能合并的索引已合并：被联合索引最左前缀覆盖的单列索引不保留、`(a,b)` 与 `(b,a)` 不两头建、等值列在前范围/排序列在后（03 分册 3.3.4） |
| [必须] | 本次改动涉及实体结构或查询语句时，已重新校验该表索引集合与查询对齐；索引调整走增量（注解补 `@Index` + 脚本补 `CREATE INDEX`/`ADD KEY`） |
| [必须] | 删除索引只以建议形式写在 MR 描述（附「哪条查询已不存在」依据），代码与 SQL 脚本中未主动 `DROP` 已有索引 |
| [必须] | `@Table` 只写在最终实体上；未被继承带字段的基类（继承字段无法用于 DSL 条件与排序） |
| [必须] | 实体主键用 `@SqlAutoValue(value = IdAutoProvider.class, insertOnly = true)`，不使用 `@GeneratedValue` |
| [必须] | 删除语义走逻辑删除（flag + `@LogicDeleteEntity` + FlagEnum），物理删除有正当理由 |
| [必须] | `@LogicDeleteEntity` 实体未调用 `GenericMapper` 的 `select` / `selectCount` / `delete`（不注入 flag 过滤，走 QueryEngine） |
| [必须] | 需整体回滚的 `insertList` / `deleteByIdList` 写路径已加事务（分批执行非原子）；明确容忍部分成功的批量写入（日志/埋点/上报）可豁免，但写入处有块注释说明理由 |
| [必须] | 表结构变更脚本同步到 `etc/sql_file/` |
| [必须] | 唯一性/非空/默认值等约束在 Service 断言中表达，`@Table` 只声明 `@Index`，建表脚本只建普通索引（总纲铁律 14 / 03 分册 3.3.3） |
| [禁止] | 无查询依据的预防性索引（「看着像条件」「万一要查」「方便人工查数据」）、唯一性兜底索引（总纲铁律 15 / 03 分册 3.3.4） |
| [禁止] | 绕过 `@Table` 注解在手写 DDL / 建表脚本里加注解中没有的索引；同组列换名重建的语义重复索引 |
| [禁止] | 任何形式的唯一索引：`@Index(unique = true)`、`UNIQUE KEY`、`CREATE UNIQUE INDEX`（把判重这部分业务逻辑放进库） |
| [禁止] | 以「区分度低」省掉状态列索引、以「表小」省掉索引；本次变更里直接 `DROP` 存量索引而不只给建议 |
| [禁止] | 用 `uniqueConstraints`、`nullable = false`、`columnDefinition` 默认值、`@JoinColumn` 外键替代业务校验 |
| [禁止] | 建表脚本用 `UNIQUE KEY` / `NOT NULL` / `DEFAULT` / `FOREIGN KEY` / `ON DELETE CASCADE` / `CHECK` / 触发器承接业务规则（主键除外） |
| [禁止] | 字符串拼接 SQL；手写 limit 分页；绕过框架 new JdbcTemplate |
| [禁止] | 用 batch 单批方法（`insertBatch`/`selectByIdListBatch`/`deleteByIdListBatch`）直调业务，传入空集合会中断执行 |
| [建议] | 条件查询优先 QueryEngine 链式；复杂 JOIN 用 `AbstractResourceCriteria` 或 Mapper 专用 `@Select`；用 `@SelectSQL` 时注解写在类上、SQL 内不自带 WHERE |

## 7.5 后端 - Service 层

| 级别 | 检查项 |
|------|--------|
| [必须] | 标准 CRUD 继承 shared-api 服务模板，覆写 `getMapper()`/`newEntity()` |
| [必须] | 业务校验全部在 Service（Controller 无校验逻辑） |
| [必须] | 多步写操作加 `@Transactional(rollbackFor = Exception.class)` |
| [必须] | 缓存读写成对：每个 `@Cacheable` 都有对应失效（注解 `@CacheEvict` 或经 `CacheManager` 编程式清除，**同一缓存二选一、不得双轨并用**；选编程式仅限“失效需早于方法体内后续动作”），写路径多入口各自失效，两处引用**同一个 `CacheNamesConstants` 常量**且 key 语义一致（03 分册 3.4.3 第 3 条） |
| [必须] | 缓存注解 `cacheNames`/`value` 引用模块内 `CacheNamesConstants`（或 `CacheKeyConstants`）常量，禁止硬编码魔法值字符串（总纲铁律 13） |
| [必须] | 跨维度派生失效走 `ICacheEvictLink` 声明而非写入点手工逐键 evict：缓存键与写入参数不在同一维度时（如按 userId 缓存、按 groupId 写入）必须补一条关联声明，并注意级联**不传递**（多级需展开为 `A → {B, C}`，装载时会告警）（03 分册 3.4.3 第 7 条） |
| [必须] | 理解缓存失效通知事件边界：`EVICTED`/`CLEARED` 在底层真实清除后才发、静默清除不发、不存在 key/空缓存仍发（不保证删到内容）、未装配缓存不发；禁止在 `onEvicted`/`onCleared` 改发 `EVICT`/`CLEAR` 造成接收端重复清除递归；**`onGet`/`onPut` 禁止发布事件**（发布会经 RabbitMQ bridge 同步取审计主体再读缓存，形成无限递归 `StackOverflowError`），只能本地派发；`EXPIRE` 的过期时间经 JSON 序列化不保型（03 分册 3.4.3 第 8 条） |
| [必须] | 公共契约方法（api 接口/Dubbo 接口/对外 Service 接口）改造走「同接口新增方法 + 旧方法 `@Deprecated`」渐进迁移（总纲铁律 11 / 03 分册 3.9） |
| [必须] | 弃用方法同时具备 `@Deprecated` 注解 + 块注释 `@deprecated`，且注明替代方法与计划移除版本 |
| [禁止] | 把缓存关联失效（级联）改为后台异步执行：源已清而目标未清的窗口内下一次认证仍命中旧快照；仅变更事件的消费方可自行异步（03 分册 3.4.3 第 7 条） |
| [禁止] | Service 感知 HTTP（request/response/AjaxResult） |
| [禁止] | 事务方法内调用 RPC/MQ 发送等不可回滚操作 |
| [禁止] | 直接修改公共契约方法签名/语义，或直接删除仍有调用方的公共方法（安全/严重缺陷、全量切换例外需在 MR 说明理由） |
| [建议] | 跨服务能力复用既有接口（IUserRemoteService 等），不重复造轮子 |

## 7.6 后端 - Controller 与接口

| 级别 | 检查项 |
|------|--------|
| [必须] | 路径与包位置一致：`/private/**`→`controller/privates`，`/public/**`→`controller/publics` |
| [必须] | 注解组合完整：`@Tag`、`@Operation`、`@ApiResponse`、`@AjaxResponseType`、`@Parameter` |
| [必须] | 私有接口至少 `@PreAuthorize("@preAuthUtils.accountActived")`，管理接口按需加权限 |
| [必须] | 返回统一 `successResult()/errorResult()`；继承 `BaseController` 并覆写 `getBusinessName()` |
| [必须] | 标准 CRUD 继承 `AbstractCrudController` 并使用默认端点流程；**能使用就使用默认能力**，无理由不得重写 `get/save/delete/query` |
| [禁止] | 复制默认 CRUD 实现另起一套；默认能力不足时未通过 `super.*` / 新增端点扩展且未在 MR 说明 |
| [必须] | Form/VO 字段 `@Schema` 描述齐全，必填标 REQUIRED |
| [必须] | 新增菜单/API 权限点已登记（type=1/2/3），前端 component 路径与 views 目录一致 |
| [禁止] | Controller 内写业务校验、直接访问 Mapper |
| [禁止] | 敏感字段（密码/token）出现在出参 VO/Form |
| [禁止] | 破坏性接口变更（改字段名/语义）未做兼容处理 |
| [建议] | 本地打开 Knife4j 验证文档渲染；接口契约同步给前端 |

## 7.7 后端 - 中间件/框架模块

| 级别 | 检查项 |
|------|--------|
| [必须] | api/impl 拆分正确：契约（接口/Property/模型）在 api，实现在 impl；api 不依赖中间件客户端 |
| [必须] | `web` 框架保持按功能域拆分的多模块结构：`web-api` 汇总全量契约，`web-core`/`web-result`/`web-context`/`web-security`/`web-generic` 各自 api/impl；api 不反向依赖 impl；消费方仅契约依赖用 `web-api`，运行时应用按需引入 `*-impl`；禁止重新引入旧 `com.tbs:web` 单体依赖（见 `web/README.md`） |
| [必须] | 模块内包结构符合 02 分册 2.1.2/2.1.2.1 分包粒度细则：按子域归包、无平铺大包、无过度拆分（总纲铁律 12） |
| [必须] | 新增配置绑定 `@ConfigurationProperties` Property 类（不加 `@Component`，Config 中 `@EnableConfigurationProperties` 激活），字段有默认值与块注释 |
| [必须] | 自动配置带 `@ConditionalOnProperty(prefix="tbs.{module}", name="enable")` 开关；同职责实现互斥装配 |
| [必须] | 模块文案走模块化 i18n（资源文件 + `AbstractMessageSourceProvider` 注册，order 错开） |
| [必须] | 存储类组件纯职责（doSave/doFetchDue/doRemove），调度与分发分离 |
| [禁止] | 零散 `@Value("${...}")` 注入；api 反向依赖 impl；双调度/双装配 |
| [禁止] | 业务代码重复 declare 交换机/队列；自建 RedisTemplate/锁用法绕过框架抽象 |
| [建议] | 提供 Noop/内存兜底实现保证未配置中间件可启动；扩展点面向接口 + 配置驱动替换 |
| [建议] | 模块 README 同步更新（概述/快速开始/配置说明/核心组件） |
| [必须] | 应用级 JSON 走 `JsonUtils`；Spring Bean 复用 Boot 唯一 `jacksonObjectMapper`，由 common customizer 统一配置，禁止 `new ObjectMapper()` 或再注册第二个 Primary ObjectMapper（总纲铁律 18 / 02 分册 2.8） |
| [禁止] | 业务代码直接 import fastjson/Gson/Hutool JSON，或直接使用 `JsonUtils.getMapperInstance()`（框架适配除外） |
| [禁止] | Jackson 模块注册使用 `modules` 覆盖其它模块；必须使用 `modulesToInstall` |
| [建议] | Dubbo/框架绑定/跨语言 SDK 例外在 MR 中说明并登记到 02 分册 2.8.2 |
| [必须] | MQ 默认 `payloadFormat=json`，须写 `messageId`/`payloadType`/`payloadFormat`/`contentType`；接收端严格按显式 `payloadFormat` 选转换器，缺失头拒绝，不保留 v1 或 JDK 兜底 |
| [必须] | 内部序列化统一使用 common 类型化载荷信封（`TypedPayloadUtils`/`TypedPayloadTransformer`/`TypedPayloadRedisSerializer`/`CacheUtils`，线格式 `{type, payload}`）；非 final 类型与强制白名单（默认 `Long`/`long`）自动套信封，String 等基础 final 值保持 raw；HTTP/前端契约（`AjaxResult` 等）不挂载自动模块仅支持显式 `@TypedPayload`；禁止全局 default typing/`@JsonTypeInfo` 类级多态；旧数据读取兼容、容错用 `parseObjectOrMap`/`parseListOrMap` 写入 Map 兜底；第三方序列化调用同一入口 `TypedPayloadUtils.serialize/deserialize`（02 分册 2.8.4） |
| [必须] | Redis 普通值序列化使用默认 `TypedPayloadRedisSerializer`（内部类型化序列化 profile，委托 `TypedPayloadUtils`）；HTTP/前端契约 mapper 不启用 default typing、不自动写入类型信息；String key 保持普通 JSON 字符串语义，非 String key 遵循内部信封策略 |
| [禁止] | 将 `RedisMqRecorder`、DB 历史 Base64 格式切到统一 JSON；把 `IDataBridge` 与 bytes 序列化职责混用 |

## 7.8 后端 - Dubbo

| 级别 | 检查项 |
|------|--------|
| [必须] | 服务接口定义在 api 模块，参数/返回值可序列化 |
| [必须] | 消费端 `@DubboReference(lazy = true)`；提供方 `@DubboService` |
| [禁止] | 自建 HTTP 调用替代 Dubbo；接口传输不可序列化对象 |

### 7.8.1 Go 轻量提供者（例外路径，见 [Go 轻量提供者指南](../go-dubbo-provider-guide.md)）

| 级别 | 检查项 |
|------|--------|
| [必须] | `service.json` 声明的接口/方法/参数/返回类型与 Go 实现同名、参数个数一致（可含 1 个 `context.Context`）；类型串为擦除 FQCN 或基本类型关键字，不带泛型 |
| [必须] | 实现结构体导出并以指针绑定，提供 `Reference() string` 返回接口全限定名；POJO 实现 `JavaClassName()` 且与配置类型串一致 |
| [必须] | 仅 `dubbo://` + hessian2、无 IDL；SPI 工厂按最小集合精确导入并锁定 `WithServerProtocolIDs(["dubbo"])`，注册 URL 不出现 `tri://`、不多出 reflection 服务 |
| [必须] | 启动发布 `ServiceDefinition` 到同一 Nacos（dataId `interface:version:group:provider:application`，group `dubbo`）；`group` 与 Java 泛化登记坐标一致 |
| [必须] | 契约变更同步配置、Go 实现、元数据与文档；公共方法改造走「新增方法 + 保留旧方法」（总纲铁律 11） |
| [禁止] | 改回 `imports` 整包导入；用 `[]interface{}` 接收参数；把数据库/容器/登记辅助产物塞进 Go 套件；新增未纳入约定目录的 Go 代码 |

## 7.9 前端

| 级别 | 检查项 |
|------|--------|
| [必须] | `npm run lint` 通过（无分号/单引号/2 空格/prefer-const） |
| [必须] | HTTP 请求一律经 `@/utils/request`，函数有完整 JSDoc |
| [必须] | 用户可见文案全部 `$t()`，中英文资源同步 |
| [必须] | 新页面：views 目录组件存在 + 后端菜单权限（type=1）登记 + component 路径正确 |
| [必须] | URL/参数结构与后端契约一致（分页 pageNum/pageSize 走 query） |
| [必须] | 错误分支处理验证（成功提示、失败展示 res.message、401/403 行为） |
| [必须] | 新增/修改页面在 375 / 768 / 820 / 992 / 1440 五档无横向溢出、无内容被裁切（05 分册 5.8） |
| [必须] | 固定宽度容器有 `max-width: 100%`；多列网格与左右双栏在平板及以下降列或堆叠 |
| [必须] | 依赖 `:hover` 显示的操作入口，在 `@media (hover: none)` 下常显（否则触摸设备不可达） |
| [禁止] | 组件内写死 768/992 断点或自行监听 resize 判断设备（应走 `utils/device.js` / `ResponsiveMixin`） |
| [禁止] | 重复实现 `element-ui.scss` 已覆盖的全局兜底（对话框/抽屉/表单标签堆叠/表格横滚/固定列隐藏等） |
| [禁止] | 绕过 request.js 自建 axios；硬编码后端地址；硬编码业务菜单路由 |
| [禁止] | Vue 3 语法混入；引入第二套 UI 框架；提交新增 console.log/debugger |
| [禁止] | 页面内自行实现登录态/权限判断（应走 permission.js 与 utils/permission） |
| [必须] | 标准 CRUD 管理页使用 `QuickUseManagementView` + `DynamicForm` + `DynamicTable` 默认能力，**能使用就使用默认能力**，无理由不得复制骨架 |
| [建议] | 删除/危险操作有二次确认；列表页遵循 查询表单+表格+分页 标准结构 |
| [建议] | `el-descriptions` 手机档降为 1 列 |
| [建议] | 样式使用 styles 变量；组件声明 PascalCase name；scoped 样式 |

## 7.10 配置与发布

| 级别 | 检查项 |
|------|--------|
| [必须] | 新配置项：Property 类字段 → Nacos 录入 → 文档（01/06 分册）一致 |
| [必须] | 错误码变更三处同步：后端 AjaxResult、前端 settings.js、04 分册码表 |
| [必须] | 生产 Knife4j 关闭、debug 级错误码不暴露内部信息 |
| [禁止] | 生产沿用 compose 默认密码；配置只改一端（前后端/Nacos 不一致） |
| [建议] | 按 06 分册发布检查单执行发布与回滚预案 |

## 7.11 评审输出格式（供人工与 AI 统一）

```
## Review 结论：通过 / 需修改 / 打回

### [必须]/[禁止] 未通过项
1. 文件:行号 — 问题描述 — 依据条款（如 03 分册 3.4.2）

### [建议] 项
1. ...

### 风险提示
（兼容性、性能、数据安全等）
```

## 变更记录

| 版本     | 时间 | 说明 |
|--------|------|------|
| 1.26.0 | 2026-12 | 7.7 新增 web 模块拆分检查项（`web-api` 契约聚合 + 五组 api/impl，禁止回退单体 `com.tbs:web`）；同步类型化载荷最终规则（强制白名单、统一 serialize/deserialize 入口、Redis 默认 `TypedPayloadRedisSerializer`）与全局文档 |
| 1.25.0 | 2026-12 | 7.7 新增类型化载荷信封检查项：内部序列化 profile 自动处理非 final 类型（`{type,payload}`，排除 `@NoTypedPayload`/配置清单与前端契约）、禁止全局 default typing/类级多态注解、旧数据兼容与 Map 兜底（配合 02 分册 2.8.4） |
| 1.24.2 | 2026-12 | 修正 7.7 Redis 检查项：不启用 default typing、不写入类型信息，停用 `tbs.json.*` 配置（配合总纲 1.15.2 / 02 分册 1.5.2） |
| 1.24.1 | 2026-12 | 修正 7.7 JSON 检查项：复用 Boot 唯一 `jacksonObjectMapper`，禁止再注册 `@Primary tbsObjectMapper`；避免双 Primary 启动失败（配合总纲 1.15.1 / 02 分册 1.5.1） |
| 1.24.0 | 2026-12 | 7.7 新增统一序列化入口检查项：MQ 默认 JSON 与双读、Redis 统一 ObjectMapper/@class 白名单、RedisMqRecorder/DB 历史格式/IDataBridge 例外禁止项（配合总纲 1.15.0 / 02 分册 2.8.3） |
| 1.23.0 | 2026-12 | 7.7 新增 JSON 统一检查项：应用级 JSON 走 `JsonUtils`、Spring Bean 用 common `@Primary ObjectMapper`、禁止 fastjson/Gson/Hutool JSON 与 `new ObjectMapper()`、模块注册用 `modulesToInstall`、例外需书面登记（配合总纲铁律 18 / 02 分册 2.8） |
| 1.22.0 | 2026-12 | 7.5 缓存事件边界项追加 [必须]：`onPut` 与 `onGet` 一样禁止发布事件（同为同步缓存回调路径，发事件经 bridge 取审计主体再读写缓存导致无限递归），只能本地派发（配合 03 分册 1.19.0） |
| 1.21.0 | 2026-12 | 7.5 缓存事件边界项追加 [必须]：`onGet` 禁止发布事件（经 RabbitMQ bridge 同步取审计主体再读缓存导致无限递归 `StackOverflowError`），只能本地派发；推翻 1.19.0 中 GET 走广播链的口径（配合 03 分册 1.18.0） |
| 1.20.0 | 2026-12 | 7.5 新增缓存失效通知事件边界的 [必须] 检查项（真实清除后才发/静默不发/成功≠删到内容/未装配不发/禁止改发请求事件递归/value 不保型），配合 03 分册 3.4.3 第 8 条 |
| 1.19.0 | 2026-12 | 7.1 新增 `[必须]` 方案按 `/ponytail` 阶梯收敛检查项（YAGNI / 复用 / 最少文件 / 根因修复），明确其「可运行自检」让位于总纲「不主动写测试」（配合总纲 1.13.0） |
| 1.18.0 | 2026-11 | 7.6/7.9 新增默认能力优先检查项：标准 CRUD 后端继承 `AbstractCrudController`、前端使用 `QuickUseManagementView` + `DynamicForm` + `DynamicTable`，禁止无理由复制默认实现；前端项由 [建议] 升为 [必须] |
| 1.17.0 | 2026-11 | 7.1 编译检查项改为 **[禁止] AI 主动执行编译/构建/lint**：编译由用户自行决定是否执行，仅用户明确要求时 AI 才可运行；推翻 1.8.0「编译由 AI 执行确认」口径（配合总纲 1.11.0） |
| 1.16.0 | 2026-11 | 7.2 新增工具类封装检查项：禁止直接 import Hutool 原始工具类、禁止对外暴露 Hutool 特有类型（配合总纲铁律 16 / 02 分册 2.7） |
| 1.15.0 | 2026-11 | 7.8 新增 7.8.1「Go 轻量提供者」专项检查项：契约一致性、真实签名/POJO、仅 dubbo+hessian2、元数据与 group 坐标、契约兼容及禁止项；详见 [Go 轻量提供者指南](../go-dubbo-provider-guide.md) |
| 1.14.0 | 2026-11 | 7.5 缓存失效项调整：「读写成对」放宽为注解与 `CacheManager` 编程式二选一（同一缓存不得双轨并用）并限定选编程式的条件；新增 [禁止] 项「不得把关联失效（级联）改为后台异步」（异步会重新打开旧快照窗口，仅事件消费方可自行异步）（配合 03 分册 1.12.0） |
| 1.13.0 | 2026-11 | 7.5 的「聚合/组装结果缓存失效键维度」必须项改为引用 `ICacheEvictLink` 关联声明，**推翻 1.12.0 的「经 CacheManager 手动逐键失效」口径**（能力已下沉至缓存框架，业务只写声明）；新增「级联不传递、多级需展开」的评审点（配合 03 分册 1.11.0） |
| 1.12.0 | 2026-11 | 7.5 新增「聚合/组装结果缓存的失效键维度」必须项：拦住本次因「注解做不到反向失效而直接不失效」导致的权限变更延迟生效问题，并明确事件派发须在缓存清除之后（配合 03 分册 3.4.3 第 7 条） |
| 1.11.0 | 2026-11 | 7.5 修正绕过 `CacheNamesConstants` 的检查项表述：原「cacheNames 蛇形命名」会在注解里直写名称，改为校验「读写成对 + 两处引用同一常量 + key 语义一致」，命名约定归 03 分册 3.4.3（配合总纲铁律 13） |
| 1.10.0 | 2026-11 | 7.4 索引项按评审意见修订（配合总纲 1.9.0 / 03 分册 3.3.4）：索引声明入口唯一为 `@Table` 注解、禁止任何唯一索引；**改为要求状态列单列索引与小表不豁免**（推翻 1.9.0 的「低区分度列不单建」）；新增「改实体/改查询必须复审索引 + 增量更新」与「删除索引只给建议、不主动 DROP」 |
| 1.9.0  | 2026-11 | 7.4 索引检查项重写（配合总纲铁律 15 / 03 分册 3.3.4）：每条索引必须有查询依据且实体与建表脚本两边一致、能合并必须合并为必须项；新增禁止无查询依据的预防性索引与低区分度单列/重复索引（**其中「低区分度单列索引为禁止项」已于 1.10.0 推翻，改为状态列必建**） |
| 1.8.0  | 2026-11 | 7.1 交付校验边界重写（配合总纲 1.7.0）：编译通过不再禁止 AI 执行，改为「AI 交付只做到静态校验 + 编译通过」；新增静态校验必项、实机自测归开发者；禁止项由「AI 代为执行编译命令」换为「AI 主动生成测试代码/声称运行期已验证」（**其中 AI 执行编译口径已于 1.17.0 推翻**） |
| 1.7.0  | 2026-10 | 7.4 批量事务检查项补充豁免口径：容忍部分成功的批量写入可不加事务，改以「写入处块注释留痕」为可评审证据（配合 03 分册 3.3.2 第 2 条） |
| 1.6.0  | 2026-10 | 7.4 自定义 SQL 检查项更新：`@SelectSQL` 的 `@Target` 已由 FIELD 修正为 TYPE，能力可用，改为校验「注解写在类上 + SQL 内不自带 WHERE」（配合 03 分册 3.3.1） |
| 1.5.0  | 2026-10 | 7.9 新增响应式检查项 6 条：五档宽度无溢出、固定宽度/多列/双栏适配、hover-only 操作常显、禁止自建断点与 resize 判定、禁止重复实现全局兜底（配合 05 分册 5.8） |
| 1.4.0  | 2026-10 | 7.4 新增「不依赖数据库能力」三条检查项：实体不声明约束、建表脚本不用 UNIQUE/NOT NULL/DEFAULT/外键/级联/CHECK 承接业务规则（配合总纲铁律 14 / 03 分册 3.3.3） |
| 1.3.1  | 2026-10 | 7.2 语言检查项更新：项目已全面 Java 化，禁止新增 Kotlin 代码与 Kotlin 依赖 |
| 1.3.0  | 2026-08 | 7.5 新增缓存名称常量检查项（配合总纲铁律 13） |
| 1.2.0  | 2026-08 | 7.2 扩展为「语言、注释与包结构」并新增分包检查项；7.7 新增模块包结构粒度检查（配合总纲铁律 12 / 02 分册 2.1.2.1） |
| 1.1.1  | 2026-08 | 7.1 明确编译验证由人工执行与确认，新增禁止 AI 代为运行编译/构建命令（**已于 1.8.0 推翻**） |
| 1.1.0  | 2026-08 | 7.5 新增公共契约方法改造兼容性检查项（配合总纲铁律 11 / 03 分册 3.9） |
| 1.0.0  | 2026-08 | 初版 |
