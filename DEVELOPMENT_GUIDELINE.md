# Abstergo Solution 开发 Guideline

> 本文档是 Abstergo Solution 项目的**开发总纲与入口**，面向人类开发者与 AI 编程助手。
> 任何新增代码、代码评审（Code Review）、AI 辅助开发，都应以本 Guideline 为准。
> 当 Guideline 与存量代码冲突时，以 Guideline 为准（存量代码视为历史遗留，逐步治理）。

## 文档索引

| 文档 | 内容 | 适用角色 |
|------|------|----------|
| [01-项目总览](docs/guideline/01-项目总览.md) | 架构、模块地图、技术栈、目录结构、环境与配置中心 | 所有人 |
| [02-中间件模块开发规范](docs/guideline/02-中间件模块开发规范.md) | 工具/中间件模块的 api/impl 拆分、包结构与分包粒度、自动装配、配置体系、模块化 i18n | 中间件开发者 |
| [03-功能模块开发规范](docs/guideline/03-功能模块开发规范.md) | 实体、Mapper、Service、Controller、Form/VO、断言与异常、Dubbo 服务 | 业务开发者 |
| [04-接口设计与上线规范](docs/guideline/04-接口设计与上线规范.md) | URL 规范、统一响应、错误码、OpenAPI 文档、权限、前后端对接流程 | 前后端开发者 |
| [05-前端开发规范](docs/guideline/05-前端开发规范.md) | Vue 2 工程规范、API 封装、国际化、动态路由、组件开发约定、响应式适配（平板/手机） | 前端开发者 |
| [06-部署与运维规范](docs/guideline/06-部署与运维规范.md) | Jenkins 流水线、Nginx 部署、Nacos 配置发布、Docker 基础设施 | 运维/全栈 |
| [07-Code Review 检查清单](docs/guideline/07-Code-Review检查清单.md) | 后端/前端逐项检查清单（必须/建议/禁止三级），可直接用于人工与 AI 评审 | 评审者/AI |
| [CRUD 控制器与前端默认能力开发指南](docs/crud-default-capabilities.md) | 后端 CRUD 控制器、前端表单/表格默认能力的设计思路、用法与使用规范 | 前后端开发者 |
| [Go 轻量提供者指南](docs/go-dubbo-provider-guide.md) | Go 侧独立 module 的实现、契约配置、类型口径、部署与验收 | Go 提供者开发者 / 运维 |

## 全局铁律（任何场景都必须遵守）

以下规则是本项目不可妥协的底线，详细说明见各分册：

1. **语言策略**：后端主体代码**统一使用 Java**。项目已全面 Java 化（含 dic-service），不再使用 Kotlin，禁止新增 Kotlin 代码与 Kotlin 依赖。
   **明确例外**：仅允许 `dubbo-go-starter/`（可复用装配库）与 `dubbo-db-demo/`（示例提供者）及今后基于该套件新建的**独立 Go module** 使用 Go，用于承载「少量简单方法、接入 Spring Boot 工程过重」的轻量 Dubbo 提供者；它们不纳入根 `pom.xml`、仅以 `dubbo://` + hessian2 注册到同一 Nacos、不承载平台核心业务与 Spring 生态能力（i18n/断言/缓存/事务等）。协议、契约与 SPI 约束见 [Go 轻量提供者指南](docs/go-dubbo-provider-guide.md)；Java 侧业务模块仍一律 Java。
2. **注释规范**：类与函数必须使用块注释（含 `@param`/`@return`）；重要代码块加总结性块注释；**禁止行尾注释**；简单代码不加注释。
3. **断言与异常**：抛异常必须走 `AssertUtil` 链式断言：
   `AssertUtil.isTrue(条件).i18n("resource.key").params(...).errorLevel(...).throwIt()`。
   **禁止** `.message(...)`、禁止直接 `throw new FormattedRuntimeException(...)`。
4. **国际化（i18n）**：所有面向用户的文案（错误提示、业务名称、界面文案）禁止硬编码（魔法值），
   后端走 i18n 资源 key，前端走 `$t()`；资源文件按 `messages-{module}.properties` / `messages-{module}_en_US.properties` 命名。
5. **配置管理**：配置项统一收拢到 `@ConfigurationProperties` 的 Property 类，**禁止**散落的 `@Value` 注入；
   模块必须提供 `tbs.{module}.enable` 总开关。
6. **职责分离**：Controller 只做 HTTP 接入、参数组装、调用服务层；**所有业务校验与规则判断在 Service 层**。
7. **模块拆分**：技术型模块必须拆分 `api`（契约，不含实现依赖）与 `impl`（实现）两个 Maven 子模块；`web` 已按功能域拆分为 `web-api` 全量契约聚合 + `web-core`/`web-result`/`web-context`/`web-security`/`web-generic` 五组 api/impl 子模块，详见 [web/README](web/README.md)。
8. **统一响应**：所有 HTTP 接口返回 `AjaxResult`（code/message/data），错误码语义全局统一（200/401/403/405/468/500 等），禁止自定义结构。
9. **接口分区**：`/public/**` 免认证，`/private/**` 必须认证；私有管理接口统一放在 `controller/privates` 包下。
10. **评审前置**：任何 MR/提交在合并前必须通过 [07-Code Review 检查清单](docs/guideline/07-Code-Review检查清单.md) 的检查。
11. **方法改造兼容**：改造或重构公共契约方法（api 模块接口、Dubbo 接口、对外 Service 接口）时，**禁止直接修改原方法签名或语义**，
    必须在同一接口下新增方法承载新逻辑，并对原方法标注 `@Deprecated`（注释中注明替代方法与计划移除版本），促进调用方缓慢迁移、保持向前兼容；
    仅当旧方法存在安全/严重缺陷，或已确认所有调用方全量切换后方可例外。
12. **规范分包**：类必须按单一职责归入语义化命名的包（全小写、单词、表意明确）；**禁止平铺大包**——包内类数量超过阈值
    或出现多个职责聚类时，必须按子域拆分子包；**禁止过度拆分**——不允许无语义的单类包与无意义的深层级嵌套。
    拆分时机与粒度标准见 [02 分册 2.1.2](docs/guideline/02-中间件模块开发规范.md)。
13. **缓存名称常量**：使用 Spring Caching 注解（`@Cacheable`/`@CachePut`/`@CacheEvict`/`@Caching` 等）时，
    `cacheNames` / `value` 一律引用模块内的常量，**禁止硬编码魔法值字符串**；
    每个模块须提供 `CacheNamesConstants`（或 `CacheKeyConstants`）类集中存放缓存名称常量，命名见名知意、与缓存在业务中的用途对应。
    缓存 TTL 等配套策略如需按名称覆盖，其 key 须与该常量取值保持一致（详见 `cache` 模块 `TbsCacheProperty.TtlConfig.overrides`）。
14. **存储层不承担业务规则**：唯一性、非空、默认值、外键与级联、状态合法性等约束，**一律在业务代码中显式校验并给出可读错误**，
    **禁止**依赖数据库的 `UNIQUE` / `NOT NULL` / `DEFAULT` / `FOREIGN KEY` / `ON DELETE CASCADE` / `CHECK` / 触发器等能力兜底。
    数据库只承担数据存放与查询加速（普通索引）；并发场景由业务层加锁或幂等键保证，不得指望数据库约束回滚兜底。
    主键生成策略不在此列。细则见 [03 分册 3.3.3](docs/guideline/03-功能模块开发规范.md)。
15. **索引由查询驱动，且只能写在 `@Table` 注解里**：索引只能从**已存在的查询**里反推，**禁止按「这个字段看着像条件」「以后可能要用」擅自加索引**。
    每一条索引都**至少要有一处切实使用它的查询**（WHERE / ORDER BY，能指出文件与方法/SQL），指不出即不建；
    索引**只能声明在实体 `@Table(indexes = ...)` 上**（建表脚本按注解同步，禁止绕过注解的手写 DDL），
    **禁止任何唯一索引**（`@Index(unique = true)` / `UNIQUE KEY` / `CREATE UNIQUE INDEX`）——唯一索引会把判重这部分业务逻辑挖进库里；
    状态类字段（`flag` / `type`）**必须保留单列索引**，不以区分度低为由省略；**小表同样要建索引**，不作豁免；
    能合并的索引必须合并（最左前缀覆盖的单列索引不保留、等值列在前范围/排序列在后、列顺序只留一套）；
    **改实体结构或改查询时必须重新校验索引**，调整以增量更新为主，**删除索引只能给建议**，代码与脚本中不主动 DROP。细则见 [03 分册 3.3.4](docs/guideline/03-功能模块开发规范.md)。
16. **第三方工具类统一走项目封装**：字符串、集合、Bean、Spring、日期时间等 Hutool 能力必须使用 `com.tbs.common.util` 下的项目封装
    （`StrUtil` / `CollUtil` / `BeanUtil` / `SpringUtil` / `TimeUtil`），**禁止**业务代码直接 `import cn.hutool.**` 使用对应原始类；
    对外方法签名、返回值与 DTO 字段**禁止出现 Hutool 特有类型**（`DateTime`、`DateUnit`、`DateField`、`DatePattern` 等），
    日期时间统一用 JDK `Date` / `LocalDateTime` / `LocalDate` / `long` / `String`。
    项目封装可能重写原方法语义（如 `StrUtil.format` 用 `{0}` 占位符，Hutool 原版为 `{}`），迁移时禁止机械替换 import。细则见 [02 分册 2.7](docs/guideline/02-中间件模块开发规范.md)。
17. **默认能力优先（强制）**：项目已提供的默认能力，**能使用就使用默认能力**，禁止重复造轮子。
    后端标准 CRUD 一律继承 `AbstractCrudController` 并使用服务模板，统一走 `AjaxResult` / `AssertUtil` / QueryEngine；
    前端管理列表优先 `QuickUseManagementView` + `DynamicForm` + `DynamicTable`，请求统一走 `request.js`，响应式统一走 `ResponsiveMixin`。
    只有默认能力确实无法满足时才允许定制，且必须通过配置项、props、插槽、服务钩子或覆写后调用 `super.*` 扩展，并在 MR 中说明理由；
    **禁止复制默认实现另起一套**。能力与用法见 [CRUD 控制器与前端默认能力开发指南](docs/crud-default-capabilities.md)。
18. **JSON 处理统一（强制）**：应用级 JSON 序列化、反序列化、对象转换与树节点处理统一走 `com.tbs.common.util.base.JsonUtils`；
    Spring Boot 容器中的 `ObjectMapper` 使用 Boot 自动配置的唯一 `jacksonObjectMapper`，由 common 的 `JsonMapperConfig` 等 customizer 统一注入配置，`JsonUtils` 优先复用该 Bean；禁止业务代码自行 `new ObjectMapper()`、额外注册第二个 Primary ObjectMapper 或直接使用 fastjson/Gson/Hutool JSON。
    MQ/cache/redis 等跨进程或持久化场景的 bytes 序列化统一以 common `ITransformer` 为 SPI，默认实现 `TypedPayloadTransformer`（内部类型化序列化 profile，非 final/强制白名单对象套 `{type,payload}` 信封并兼容旧普通 JSON）；`JsonTransformer` 保留纯 JSON 转换，各模块只做薄适配。第三方可直接调用 `TypedPayloadUtils.serialize/deserialize` 保持一致；
    不启用 Jackson 全局 default typing，HTTP/前端契约 mapper 不携带类型信息；内部 profile（`jsonTransformer`/Redis 值序列化/`CacheUtils`）统一按类型化载荷信封处理，`CacheUtils` 已移除独立 default typing mapper。RedisMqRecorder、DB 历史 Base64 格式、Dubbo RPC、跨语言 SDK/前端及 `SimpleTokenModel` 的 `@JsonTypeInfo` 作为书面例外纳入例外清单，细则见 [02 分册 2.8](docs/guideline/02-中间件模块开发规范.md) 与 [类型化载荷序列化能力说明](docs/typed-payload-serialization-guide.md)。

## AI 辅助开发使用说明

AI 助手在本项目中工作时：

1. **先读规范**：按任务类型先阅读对应分册（如写中间件先读 02，写业务先读 03，写前端先读 05）。
2. **再读存量**：修改既有模块前，先阅读该模块 README 与相邻同类实现，保持风格一致。
3. **生成代码自查**：产出代码后，逐项对照 07 检查清单自检，尤其是断言写法、i18n、注释格式三项高频违规点。
4. **不确定即询问**：涉及架构决策（新模块拆分方式、新中间件引入、接口契约变更）时，必须先向用户确认，不得擅自决定。
5. **交付校验边界**：AI 交付时的验证范围**仅限静态校验**——对照 07 检查清单逐项核查
   （断言写法、i18n、注释格式、分包、契约兼容等）与依赖/前后端一致性核对。
   **AI 不主动执行编译/构建/lint 命令**（后端 `mvn compile`、前端 `npm run lint`、Go 侧 `go build ./...` / `go test ./...` 等），
   编译与否由用户自行决定；**仅当用户明确要求**时 AI 才执行，并如实报告命令与结果，未执行时交付结论标注「编译待用户自行执行」。
   超出静态校验的一切验证（编译、启动、接口联调、页面实机操作、响应式五档实测、落库结果核对）**一律由开发者本人在环境中完成**，
   AI 不得声称已完成，涉及运行期行为的结论须标注「待人工实机验证」。
6. **不主动生成单元测试**：AI **禁止主动新增任何测试代码**——后端 JUnit 单元测试、集成测试，前端 jest 测试，
   以及自检类/断言式 demo 文件；本项目的功能验证一律由用户在**实机**上进行。
   即便 `/ponytail` 等规则要求「非平凡逻辑留一个可运行自检」，在本项目中也让位于本条。
   仅当用户**明确要求进行测试编写**时，AI 才按指定范围编写测试。
7. **方案收敛（ponytail）**：设计与实现按 YAGNI → 复用已有 → 标准库 → 平台特性 → 已有依赖 → 一行代码 → 最小实现的阶梯逐级收敛，
   禁止引入未要求的抽象、依赖与文件；缺陷修复先定位并修复根因（共享逻辑一次修好），不在每个调用点打补丁。
   `/ponytail` 的「可运行自检」要求在本项目让位于第 6 条，改由第 5 条静态校验与人工实机验证覆盖；
   易漏点仍按第 8 条沉淀到文档，不写自检/测试代码。
8. **检查项沉淀到文档**：需要长期提醒的易漏点（如缓存失效、菜单权限登记、错误码三处同步）写入本 Guideline 对应分册的
   规范条目与 07 检查清单，**不以内嵌自检代码/测试代码的形式落地**。

## 维护约定

- Guideline 与代码同步演进：新增重要约定时，先更新本文档再落地代码。
- 各分册末尾附"变更记录"，记录约定变更的原因与时间。

---

**版本**: 1.16.0　**最后更新**: 2026-12　**维护人**: abstergo

## 变更记录

| 版本 | 时间 | 说明 |
|------|------|------|
| 1.16.0 | 2026-12 | `web` 模块按功能域拆分为聚合模块 + `web-api` 全量契约聚合 + `web-core`/`web-result`/`web-context`/`web-security`/`web-generic` 五组 api/impl 子模块，铁律 7 补充拆分约定并同步 web/README 迁移映射；07 清单新增 web 拆分检查项 |
| 1.15.4 | 2026-12 | 铁律 18 序列化口径更新：内部序列化统一类型化载荷信封（`TypedPayloadTransformer`/`ITypedPayloadFormat`/`TypedPayloadUtils` 统一入口），移除 `CACHE_UTILS_SET` 受限 default typing 例外，HTTP/前端契约 mapper 保持不携带类型信息（`SimpleTokenModel` 的 `@JsonTypeInfo` 登记为例外）；同步详细文档 |
| 1.15.3 | 2026-12 | 明确 `CACHE_UTILS_SET` 类型信息唯一例外：`CacheUtils` 类内使用独立受限 default typing mapper 序列化为 JSON 字符串存储、读取还原，不进入全局 mapper（配合 02 分册 1.5.3；**该例外已于 1.15.4 移除**） |
| 1.15.2 | 2026-12 | 取消 default typing / `@class` 类型信息方案，停用 `tbs.json.*` 与专用序列化 mapper；Redis 普通值使用 Boot 统一 ObjectMapper，JSON 不携带类型信息（推翻 1.15.0 中受控 `@class` 的表述） |
| 1.15.1 | 2026-12 | 修正铁律 18 的 ObjectMapper 口径：不额外注册 `tbsObjectMapper`，复用 Boot 唯一 `jacksonObjectMapper`，由 common customizer 统一配置，避免双 Primary 启动失败（推翻 1.14.0 中「common 提供唯一 @Primary Bean」的表述） |
| 1.15.0 | 2026-12 | 铁律 18 补充统一序列化 SPI：MQ/cache/redis 以 `ITransformer` 为 bytes 序列化入口、默认 `JsonTransformer`/`JsonUtils`，统一 ObjectMapper 通过 `tbs.json.*` 全局启用受控 `@class` 类型信息；MQ 默认格式切 JSON 并保留 JDK 兼容读取（**其中 `tbs.json.*`/`@class` 与 JDK 兼容读取已于 v1.8 分别被类型化载荷信封与删除 `JdkMqPayloadConverter` 取代，当前口径见 1.16.x 与 02 分册 2.8**） |
| 1.14.0 | 2026-12 | 新增铁律 18「JSON 处理统一」：应用级 JSON 走 common `JsonUtils`，Spring Boot `ObjectMapper` 由 common 提供唯一 `@Primary` Bean；框架绑定、Dubbo RPC 与跨语言 SDK/前端列入例外清单（细则见 02 分册 2.8 / 07 清单） |
| 1.13.0 | 2026-12 | AI 辅助开发说明新增第 7 条「方案收敛（ponytail）」：YAGNI / 复用 / 最少文件阶梯与根因修复要求；明确其「可运行自检」让位于第 6 条「不主动写测试」，原第 7 条顺延为第 8 条；07 清单 7.1 同步新增检查项 |
| 1.12.0 | 2026-11 | 新增全局铁律 17「默认能力优先」：项目已提供的默认能力能使用就使用，禁止复制默认实现；后端 CRUD 走 `AbstractCrudController` + 服务模板，前端管理页走 `QuickUseManagementView` + `DynamicForm` + `DynamicTable`，扩展走配置/插槽/钩子/`super.*` 并在 MR 说明原因；细则见 [CRUD 控制器与前端默认能力开发指南](docs/crud-default-capabilities.md) |
| 1.11.0 | 2026-11 | AI 交付校验边界收紧：**AI 不主动执行编译/构建/lint**（`mvn compile`/`npm run lint`/`go build`/`go test` 等），由用户自行决定是否执行，仅用户明确要求时 AI 才运行；推翻 1.7.0/1.8.0/1.10.0 中「编译由 AI 执行确认」口径，未编译时交付结论标注「编译待用户自行执行」 |
| 1.10.0 | 2026-11 | 新增 [Go 轻量提供者指南](docs/go-dubbo-provider-guide.md) 并纳入文档索引；铁律 1 增加「独立 Go module 轻量提供者」明确例外与能力边界；AI 交付校验边界的编译通过补入 Go 侧 `go build ./...` / 既有 `go test ./...` |
| 1.9.0 | 2026-11 | 铁律 15 按评审意见修订：索引**声明入口唯一为 `@Table` 注解**（禁止绕过注解的手写 DDL）、**禁止任何唯一索引**（代替业务判重的索引不得出现）；**状态列必须建单列索引**、**小表不豁免**（推翻原两条）；新增「改实体结构/改查询必须复审索引」与增量更新原则，**删除索引只给建议、不主动 DROP**；细则见 03 分册 3.3.4 |
| 1.8.0 | 2026-11 | 新增铁律 15「索引由查询驱动」：禁止无查询依据的预防性索引，每条索引至少对应一处真实 WHERE/ORDER BY，能合并的（最左前缀/列顺序/低区分度）必须合并，查询下线时同步回收索引；细则见 03 分册 3.3.4（**其中「低区分度列不单建」与「回收索引」已于 1.9.0 推翻**） |
| 1.7.0 | 2026-11 | AI 交付校验边界确立：AI 只做**静态校验 + 编译通过**（`mvn compile`/`npm run lint` 由 AI 执行确认，取代原「禁止 AI 代为运行编译」条款），启动/联调/实机/响应式等运行期验证归开发者；明确**禁止主动生成单元测试**（JUnit/jest/自检类 demo），新增「检查项沉淀到文档」条目（**其中编译由 AI 执行确认已于 1.11.0 推翻**） |
| 1.6.0 | 2026-10 | AI 辅助说明新增「不主动编写测试」：AI 禁止主动新增测试文件/方法，功能验证由用户实机进行，仅在用户明确要求时编写测试 |
| 1.5.0 | 2026-10 | 05 分册新增 5.8「响应式适配（平板/手机）」：断点唯一真源、`@container`/`@media`/Mixin 三套机制分工、全局兜底清单、新增页面必须自处理的场景与模板；07 分册 7.9 同步新增对应检查项 |
| 1.4.0 | 2026-10 | 新增铁律 14「存储层不承担业务规则」：唯一/非空/默认值/外键/级联/CHECK 等约束一律由业务代码校验，禁止依赖数据库能力兜底；细则见 03 分册 3.3.3 |
| 1.3.1 | 2026-10 | 铁律 1 语言策略更新：项目已全面 Java 化（dic-service 存量 Kotlin 已重写为 Java），不再保留「存量 Kotlin 仅维护」表述 |
| 1.3.0 | 2026-08 | 新增铁律 13「缓存名称常量」：Caching 注解 cacheNames 禁止魔法值，模块须设 `CacheNamesConstants` 集中管理 |
| 1.2.0 | 2026-08 | 新增铁律 12「规范分包」：按职责适当且规范地分包，禁止平铺大包与过度拆分；细则见 02 分册 2.1.2 |
| 1.1.1 | 2026-08 | AI 辅助说明新增「不执行编译验证」：编译/构建验证一律由人工执行与确认（**1.7.0 一度调整为 AI 执行，1.11.0 重新确立 AI 不主动编译**） |
| 1.1.0 | 2026-08 | 新增铁律 11「方法改造兼容」：公共契约方法改造走新增方法 + 弃用旧方法的渐进迁移模式 |
| 1.0.0 | 2026-08 | 初版 |
