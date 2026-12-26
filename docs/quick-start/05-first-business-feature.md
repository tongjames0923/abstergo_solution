# 首个业务功能：新增一个后台管理模块

> 适用读者：准备完成第一次二次开发的后端/前端开发者。
> 前置：已完成 [1-环境要求](./01-environment.md)、[2-后端启动](./02-backend-start.md)、[3-前端启动](./03-frontend-start.md)、[4-首个 API 调用](./04-first-api-call.md)。
> 读完能做到：按项目默认能力新增一个带列表/新增/编辑/删除/分页/权限/国际化的后台 CRUD 功能，并知道自检与验收方式。
> 事实基线：`system/system-api/.../AbstractCrudController.java`、`docs/crud-default-capabilities.md`、`app-ui-vue/src/components/QuickUseManagementView/index.vue`、`docs/guideline/03~07`（最后核对：2026-12-26）。
> 范围边界：本文是**操作教程**，不在仓库中直接新增示例业务代码；示例以“公告管理/`Notice`”命名演示，落地时请按实际业务域命名并遵循 [03](../guideline/03-功能模块开发规范.md)、[04](../guideline/04-接口设计与上线规范.md)、[07](../guideline/07-Code-Review检查清单.md)。

## 1. 先判断：是否适合默认 CRUD 路径

优先选择标准后台 CRUD（列表查询、分页、新增、编辑、删除/禁用），因为项目已有完整默认能力：

- 后端：`AbstractCrudController<T, K, Q>`（位于 `system/system-api` 的 `com.tbs.app.web`）+ `IServiceTemplate` / `AbstractLogicDeleteFullFeatureServiceTemplate`；
- 前端：`QuickUseManagementView` + `DynamicForm(WithApi)` + `DynamicTable`；
- 通用能力：统一 `AjaxResult`、断言/i18n、权限、分页 `PageVO`、逻辑删除与事务、缓存失效。

如果功能包含复杂状态机、多表聚合、支付/库存等高风险链路或非标准交互，不要硬套 CRUD：阅读 [架构与开发规范说明](../architecture-and-development-guide.md) 第 5.2 节的替代路径（覆写部分模板方法/新增领域端点）。

## 2. 后端步骤

| 步骤 | 应该做什么 | 关键约束与参考 |
|------|------------|----------------|
| 1. 建模与实体 | 确定业务域、字段（如 `id`、`title`、`content`、`status`、`sort`、`createTime`、`updateTime`）；Entity 放 `shared-pojo` 或业务模块 `*-api`；实现 `IBaseEntity<Long>`、显式 `@Column` 蛇形映射 | 逻辑删除用 flag + `@LogicDeleteEntity`；金额/状态类型与现有风格一致；不要用数据库唯一约束/FK/默认值承载业务规则（[03 分册 3.2-3.3](../guideline/03-功能模块开发规范.md)） |
| 2. 表与索引 | 本地开发可依托 `jkit.sql.auto`（`mode: update`）自动补表/索引；需要上线时把增量 SQL 放入 `etc/sql_file/` | 索引必须来自真实查询，只写在实体 `@Table(indexes=...)`；禁止唯一索引；状态类字段保留单列索引；变更实体/查询后重新核对（[总纲铁律 14-15](../../DEVELOPMENT_GUIDELINE.md)、[07 清单 7.4](../guideline/07-Code-Review检查清单.md)） |
| 3. Form / VO / Q | 入参 Form、出参 VO、查询条件 `Q`（实现 `IQueryCriteria`，按项目条件后缀约定如 `xxxLike`/`xxxEquals`/`xxxRange`）；Form/VO 字段加 `@Schema`，必填加校验注解 | Controller 入参用 `@Valid`；VO 不暴露不需要的内部字段/敏感字段；Q 字段与查询表单、转换器一致（[crud-default-capabilities.md](../crud-default-capabilities.md) 3.1） |
| 4. Mapper / Service | Mapper 继承 `GenericMapper` 或按项目约定；Service 接口继承 `IServiceTemplate<T, K>`，实现继承 `AbstractLogicDeleteFullFeatureServiceTemplate`（默认首选）并按需覆写钩子 | 业务校验全部在 Service：`AssertUtil.isTrue(条件).i18n("key").params(...).errorLevel(...).throwIt()`；事务、审计、缓存失效由模板统一处理；禁止 Service 返回 `AjaxResult` 或感知 HTTP（[03 分册](../guideline/03-功能模块开发规范.md)） |
| 5. i18n 资源 | 新增业务错误/提示 key 写入模块 `messages-{module}.properties` 与 `messages-{module}_en_US.properties` | key 中英文同步；禁止硬编码文案；前端提示文案来自后端 `message` 或前端 `$t()`（[i18n 实现说明](../i18n-implementation-guide.md)） |
| 6. Controller | 新建 `NoticeController extends AbstractCrudController<NoticeEntity, Long, NoticeCriteria>`，注入 Service 实现 `getService()` 与 `getBusinessName()`；在私有控制器包 `com.tbs.app.controller.privates...` 下声明 HTTP 映射（如 `/private/admin/notice`） | `AbstractCrudController` 的 `get/save/delete/query` **不带 HTTP 注解**，子类需自行声明 `@GetMapping`/`@PostMapping` 等并调用 `super.*`；返回 `AjaxResult`；补齐 `@Tag`/`@Operation`/`@ApiResponse`/`@Parameter`/`@AjaxResponseType`；`save` 运行时 data 为 `List<T>`、`delete` 为 `T`、`query` 为 `PageVO<T>`，按真实运行类型声明，不要照抄存量偏差；按需加 `@PreAuthorize("@preAuthUtils.accountActived")` 等权限表达式（[04 分册 4.2-4.5](../guideline/04-接口设计与上线规范.md)） |
| 7. 权限与菜单 | 在权限管理登记菜单（type=1）、API 权限（type=3）与按钮权限编码，给角色授权 | 只加前端按钮权限不够，后端接口权限与 `uri`/`method` 也需要匹配；管理员与普通角色行为按项目权限模型验证（[04 分册 4.4](../guideline/04-接口设计与上线规范.md)） |

## 3. 前端步骤

| 步骤 | 应该做什么 | 关键约束与参考 |
|------|------------|----------------|
| 1. API 封装 | 新建 `app-ui-vue/src/api/notice.js`，用 `request` 封装查询/新增/编辑/删除接口，补 JSDoc | 禁止直接 import axios；分页参数 `pageNum`/`pageSize` 走 `params`，查询条件走 `data`（[05 分册 5.4](../guideline/05-前端开发规范.md)） |
| 2. 页面骨架 | 在 `src/views/.../index.vue` 新建页面，使用 `QuickUseManagementView` 编排查询表单 + 表格 + 新增/编辑弹窗 | 必填 props：`configName`、`searchHandler`；常用可选：`mainTitle`、`columns`、`addFormConfigName`、`addHandler`、`editFormConfigName`、`editHandler`、`deleteHandler` 等；`searchHandler` 必须返回 `request.js` 的**完整响应对象**（内部取 `res.data.data` 与 `res.data.total`）（[crud-default-capabilities.md](../crud-default-capabilities.md) 2.2、3.6） |
| 3. 表单配置 | 用项目的表单配置能力（`FormCreator`「从 Controller 生成」/`FormEditor` 或已有 `configName`）配置查询/新增/编辑表单字段 | 表单配置属于“配置一次多处使用”：先用 `FormCreator` 从 Controller 元信息生成草稿，预览确认后在 `FormEditor` 微调保存；公开能力通过配置键从服务端取（[crud-default-capabilities.md](../crud-default-capabilities.md) 1.3、3.6） |
| 4. 表格与接入 | `QuickUseManagementView` 默认组合 `DynamicTable` 与 `DynamicFormWithApi`；如需直接使用 `DynamicTable`，按其 `dataFetcher` 契约返回 `{ data, total }` | 需分页时传 `pageNum`/`pageSize` 并保持字段命名一致；不要复制通用组件源码（[crud-default-capabilities.md](../crud-default-capabilities.md) 3.6） |
| 5. 权限、国际化与响应式 | 按钮/操作按项目权限指令与编码控制；全部界面文案走 `$t()` 并同步中英文案；响应式使用项目 `ResponsiveMixin`/既有约定 | 动态菜单/路由由后端下发；页面路径与路由 `component` 对应；组件内不自行判定设备档位（[05 分册](../guideline/05-前端开发规范.md)） |

> 补充：若表单字段与查询条件有特殊转换，优先用 `queryTransformer`/`sortTransformer`/`pageTransformer` 等已有扩展点；业务请求与展示分离，展示逻辑放组件/slot，请求放处理器。

## 4. 验收清单

- [ ] 管理员能看到“公告管理”菜单，页面能分页查询、按条件筛选、重置。
- [ ] 新增/编辑弹窗校验生效（必填/格式错误返回统一错误响应并在界面提示）。
- [ ] 列表数据变更后刷新可见，删除/禁用行为符合业务状态约定（逻辑删除/状态字段语义正确）。
- [ ] 普通角色未授权时看不到菜单与按钮；直接调用未授权接口被后端拒绝。
- [ ] 分页参数与返回结构为 `PageVO{total,data}`；列表/详情不暴露敏感或多余字段。
- [ ] 中英文文案均生效（切换语言/传 `Accept-Language` 验证）。
- [ ] 业务错误码/提示走 i18n 资源；新增 key 中英文两套齐全。
- [ ] 涉及索引或表结构变化时，实体 `@Table(indexes=...)` 与 `etc/sql_file/` 增量脚本一致。
- [ ] 已对照 [07 检查清单](../guideline/07-Code-Review检查清单.md) 完成静态自检；核心路径与至少一个错误分支由开发者实机验证（AI 仅做静态校验）。

## 5. 交付与文档

1. 按 [07 检查清单](../guideline/07-Code-Review检查清单.md) 逐项核查（断言写法、i18n、注释格式、分包、契约兼容、索引/数据库边界等）；
2. MR 中说明方案动机、是否复用默认能力、影响面与验证方式；
3. 若涉及模块行为变化，同步更新对应模块 `README.md`；新增长期约定时先更新 [DEVELOPMENT_GUIDELINE.md](../../DEVELOPMENT_GUIDELINE.md) 与相关分册并记录变更；
4. 不主动新增单元测试/自检代码文件（遵循项目 AI 协作边界，除非明确要求编写测试）。

下一步：需要接入第三方或轻量 RPC 时看 [6-第三方接入](./06-third-party-integration.md)；遇到联调问题看 [7-常见问题排查](./07-troubleshooting.md)。

## 检查题

问题：`AbstractCrudController` 已经实现了 `get/save/delete/query`，为什么子类还要写 HTTP 注解？
答案：模板方法故意不带 Spring MVC 注解，由业务 Controller 自行声明路径、方法、权限与 OpenAPI 注解后调用 `super.*`。
为什么：这样同一套模板可复用在不同分区（`/public/**`、`/private/**`）与不同权限级别；按 [04 接口设计与上线规范](../guideline/04-接口设计与上线规范.md) 要求 Controller 显式声明契约，不能依赖基类隐式暴露接口。

问题：`QuickUseManagementView` 的 `searchHandler` 可以直接返回后端 `PageVO` 吗？
答案：不可以，它必须返回 `request.js` 的完整响应对象，组件内部读取 `res.data.data` 与 `res.data.total`。
为什么：包装器统一从完整响应中解析列表与总数；返回 `PageVO` 会导致表格取不到数据。
