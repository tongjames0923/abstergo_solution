# 国际化（i18n）功能说明

> 适用分支：`i18n-advanced`。本文描述当前工作树中**实际生效**的国际化实现：通用 i18n 基础设施 + 数据库动态消息源 + 后台消息管理页面。文中文件路径均相对仓库根目录。

## 1. 功能概述

系统国际化由三层能力组成：

1. **语言上下文**：从 HTTP 请求解析语言偏好，存入线程上下文，支持异步任务传播，并在请求结束时清理，避免线程复用导致语言串台。
2. **消息解析**：各模块通过 `IMessageSourceProvider` 自动注册 `messages-*.properties` 资源；业务代码统一通过 `I18nUtil` 取文案，找不到时回退为消息 key。
3. **运行时维护**：国际化消息存入数据库表 `t_system_i18n_message`，由 `I18nServiceImpl` 作为**自定义消息源**参与逐层协商；启动时全量加载为进程内快照，通过管理接口写入后事务提交即全量重载，另提供手动刷新入口。

核心结论：

- 默认语言为 `zh_CN`；无语言上下文时使用默认语言，未命中时回退到 properties 默认语言，最后返回消息 key。数据库消息不参与默认语言兜底。
- 解析优先级：按 `(key, locale)` 逐层执行 **DB 精确 locale → properties 精确 locale → properties 默认 locale → key**；数据库消息不参与默认语言兜底。
- 数据库消息不走 Spring Cache / Redis，使用进程内不可变快照；写入接口提交后整体替换，支持手动全量刷新。

## 2. 本次实现范围

| 提交 | 内容 | 主要文件 |
|------|------|----------|
| `71350535` | 新增国际化消息管理功能（接口、服务、实体/条件、前端页面与 API、中英文案、`I18nUtil` 自定义消息源扩展） | `I18nMessageController.java`、`I18nServiceImpl.java`、`I18nMessageAdminView/index.vue`、`api/i18n.js`、`SystemI18nMessageEntity.java`、`I18nUtil.java` |
| `f3871b7c` | 消息查询引入缓存并支持写操作失效（该方案已被下方“当前改造”替换） | `I18nMessageCacheStore.java`、`CacheNamesConstants.java`、`I18nServiceImpl.java` |
| `11bb67e3` | `handleDelete` 参数改为实体对象以适配基类签名 | `I18nServiceImpl.java` |
| 当前改造 | 缓存改为进程内快照（启动预热 + 写后提交重载 + 手动刷新）；修复逐层 fallback、移除 DB 默认语言兜底；Locale 规范化 + 单次语言码回退；启动顺序改为 QueryEngine 先、i18n 紧随；补全全链路日志；异常按 `AssertUtil.throwError` + `ExceptionUtil` 包装；修复编辑禁用状态被忽略 | `I18nUtil.java`、`I18nServiceImpl.java`、`I18nService.java`、`I18nMessageController.java`、`QueryEngine.java`、`StartUpConfig.java`、`ViewController.java`、`api/i18n.js` |

## 3. 端到端处理流程

```text
启动阶段：
  StartUpConfig 按 Ordered 升序执行 IStartup
  → QueryEngine(HIGHEST_PRECEDENCE) 初始化，static instance 就绪
  → I18nServiceImpl(HIGHEST_PRECEDENCE + 1) 注册自定义源并预热快照
  → 其他 IStartup 任务

请求阶段：
  前端语言偏好（cookie: language）
    → axios 请求头 Accept-Language: en_US / zh_CN
    → I18nFilter（HTTP 入口） → I18nContextHolder（ThreadLocal）
    → 业务代码 I18nUtil.get(key, args) / AssertUtil.i18n(key)
        → DB(key, 请求 locale) → properties(key, 请求 locale)
        → properties(key, 默认 locale) → 兜底返回 key 本身
    → 请求结束：I18nContextClean 清理 ThreadLocal

管理端维护流程：
  页面表单 → POST /private/admin/i18n/message/save|delete/{id}
  → I18nServiceImpl 写库 → 事务提交后 refreshCache() 全量重载快照
  人工修正数据后：POST /private/admin/i18n/message/refresh → 全量重载快照
```

## 4. 语言识别与上下文管理

### 4.1 识别优先级

`web/web-context-impl/src/main/java/com/tbs/web/context/filter/I18nFilter.java`（`@Order(HIGHEST_PRECEDENCE + 10)`，在 Spring Security 之前执行）按以下顺序解析，命中即停止：

| 优先级 | 来源 | 示例 |
|--------|------|------|
| 1 | 请求参数 `lang` / `locale` | `?lang=zh_CN`，仅在 `tbs.i18n.url-param-override=true` 时启用 |
| 2 | 请求头 `Accept-Language` | 按 `q` 权重降序取首个 `q>0` 的语言，`q=0` 跳过 |
| 3 | 请求头 `X-Lang` / `X-Locale` | `X-Lang: en_US` |
| 4 | 未命中 | 不设置上下文，由 `I18nContextHolder` 返回默认语言 `zh_CN` |

解析规则：统一由 `I18nUtil.parseLocale` / `I18nUtil.parseAcceptLanguage` 处理，`-` 归一为 `_`，语言小写、地区大写；`en-us` → `en_US`，单独的 `en` → `en`。`Accept-Language` 使用 JDK `Locale.LanguageRange` 解析权重，解析异常时回退到首段兼容处理。

`web/web-context-impl/src/main/java/com/tbs/web/context/intercept/impl/I18nInterceptor.java` 是 AOP 层备份：仅当 `I18nContextHolder.hasLocale()` 为 `false` 时才按同样规则解析，避免在 Filter 已设置时重复覆盖。

配置边界：URL 参数覆盖默认关闭（`url-param-override=false`），避免同一 URL 按参数返回不同语言导致 CDN/代理缓存与 SEO 问题；内部后台通过 `app/src/main/resources/application-tbs.yml` 显式开启以保留手工切换能力。详见 10.4。

### 4.2 上下文生命周期

- `common/src/main/java/com/tbs/common/i18n/I18nContextHolder.java`：`ThreadLocal<Locale>` + 静态默认语言；`getLocale()` 未设置时返回默认值，`getLocaleNullable()` 返回真实设置值。
- `web/web-context-impl/src/main/java/com/tbs/web/context/impl/I18nContextClean.java`（`getOrder()=10`）：在 `RequestContextLifecycleFilter`（`com.tbs.web.context.filter`，`HIGHEST_PRECEDENCE + 5`）的 finally 清理管道中调用 `clear()`；该过滤器比 `I18nFilter` 更早进入、更晚退出，保证清理发生在所有下游阶段之后。
- 异步任务：`common/src/main/java/com/tbs/common/i18n/I18nContextPropagator.java` 注册为 `ContextPropagator`，提交任务时快照 Locale、工作线程执行前恢复、finally 恢复工作线程原值（兼容 `CallerRunsPolicy` 回退执行）。
- 前端：`app-ui-vue/src/i18n/index.js` 从 cookie `language` 取语言（默认 `zh`）；`app-ui-vue/src/utils/request.js` 在请求拦截器中将其转换为 `Accept-Language: en_US / zh_CN`。

## 5. 消息源与资源文件

### 5.1 配置项

配置类：`common/src/main/java/com/tbs/common/config/property/I18nProperty.java`，前缀 `tbs.i18n`。

| 配置键 | 代码默认值 | `app/src/main/resources/application-tbs.yml` 当前值 | 说明 |
|--------|-----------|---------------------------------------------------|------|
| `enabled` | `true` | `true` | 关闭后 `I18nAutoConfiguration` 不装配 |
| `basenames` | 空列表 | 注释掉，由 Provider 自动注册 | 可追加额外资源 basename |
| `encoding` | `UTF-8` | `UTF-8` | 资源文件编码 |
| `default-locale` | `zh_CN` | `zh_CN` | 默认语言，同时写入 `I18nContextHolder` |
| `cache-seconds` | `3600` | `3600` | Spring `ResourceBundleMessageSource` 资源缓存秒数 |
| `use-code-as-default-message` | `true` | `true` | 找不到消息时返回 key |
| `url-param-override` | `false` | `true` | 是否允许 `?lang` / `?locale` 覆盖浏览器语言；C 端应保持默认 |

### 5.2 资源组织与自动注册

- `I18nAutoConfiguration` 收集所有启用的 `IMessageSourceProvider` Bean，按 `getOrder()` 升序注册 basename，再追加 `tbs.i18n.basenames` 中的值，`LinkedHashSet` 去重；全部为空时回退到 `messages`。
- 资源命名规律：**无语言后缀的 `messages-xxx.properties` 为默认中文，`messages-xxx_en_US.properties` 为英文**；资源位于 `src/main/resources/i18n/` 时，basename 带 `i18n/` 前缀。
- 典型 Provider：`CommonMessageSourceProvider`（`messages-common`，order=-1000）、`SystemMessageSourceProvider`（`messages-system`，order=-500）、`WebMessageSourceProvider`（`messages-web`，order=-200）、app 的 `i18n/messages-app` 等。
- 各模块 key 常量集中在 `*I18nConstant.java`（如 `CommonI18nConstant`、`WebI18nConstant`、`SystemI18nConstant`），避免散落字符串。
- 扩展方式：新增模块实现/继承 `AbstractMessageSourceProvider` 并注册为 Spring Bean；或调用 `I18nUtil.setCustomMessageSource(IMessageSource)` 注入非 Spring 的自定义源。

## 6. 数据库动态消息源

### 6.1 数据表与实体

实体：`shared/shared-pojo/src/main/java/com/tbs/shared/pojo/entity/SystemI18nMessageEntity.java`，映射表 `t_system_i18n_message`。

| 字段 | 说明 |
|------|------|
| `id` | 主键，插入时自动生成 |
| `message_key` | 消息 key，索引 `idx_message_key` |
| `message_locale` | 语言区域，如 `zh_CN`、`en_US`；索引 `idx_message_locale` |
| `message_value` | 消息模式，支持 `MessageFormat` 占位符（如 `{0}`） |
| `flag` | 状态：`1` 启用、`-1` 禁用/删除（与 `CommonFlagEnum` 一致） |
| `create_by` / `update_by` / `delete_by` / `create_time` / `update_time` / `delete_time` | 审计字段 |

查询条件：`shared/shared-pojo/src/main/java/com/tbs/shared/pojo/criteria/CommonI18nCriteria.java` 提供 `messageKeyEquals`、`messageLocaleEquals`、`flagEquals` 三个精确条件，并标注 `@LogicDeleteEntity(activeFlagValues = {1, -1})`。

### 6.2 查找与格式化

`system/default-system-impl/src/main/java/com/tbs/app/service/impl/view/I18nServiceImpl.java` 实现 `IMessageSource`，但在 `I18nUtil` 的协商链中只承担“数据库精确 locale 命中”这一层：

1. `findMessage(code, locale)` 用 `I18nUtil.normalizeLocale(locale)` 得到唯一键，从按 code 的快照映射中精确取值；未命中时只回退一次到该 Locale 的语言码（兼容数据库中按 `zh` / `en` 配置的文案），不做默认语言兜底，也不再猜测 BCP47 / Java 格式。
2. `getMessage(...)` 未命中时返回调用方给定的 `defaultMessage`（默认即 `code`）；`I18nUtil` 用哨兵值识别未命中并继续下一层。`hasMessage(code, locale)` 表示精确命中或语言码回退命中。
3. 有参数时使用 `new MessageFormat(pattern, locale).format(args)`；格式非法则返回兜底文案。
4. 内存快照只包含 `flag=1` 的记录；编辑时把 `flag` 改为 `-1` 会写库并在提交后重载快照，该 locale 随即失效。

`I18nUtil` 的跨源协商顺序为：

```text
DB(key, 请求 locale) → properties(key, 请求 locale)
  → properties(key, 默认 locale) → 默认值/key
```

该顺序保证目标语言的数据库文案未启用时，不会串到数据库中已启用的中文文案；英文环境优先取 properties 英文条目，properties 也没有时按默认语言的 properties 文案或 key 兜底。数据库记录 `flag=-1` 后不再进入内存快照，编辑接口可以把状态改为禁用。

启动时装配：`app/src/main/java/com/tbs/app/config/BuisnessBeanConfig.java` 声明 `I18nService` Bean；`QueryEngine` 以 `Ordered.HIGHEST_PRECEDENCE` 最先启动，`I18nServiceImpl` 实现 `IStartup` 并以 `Ordered.HIGHEST_PRECEDENCE + 1` 紧随其后，在 `startUp()` 中调用 `I18nUtil.setCustomMessageSource(this)` 并预热内存快照，预热失败只告警不阻断启动。

#### 6.2.1 Locale 规范化

- 写入：新增/编辑时把 `messageLocale` 规范化为“语言小写 + 地区大写”（如 `en_US`），唯一性校验基于规范化值；`en-us` 与 `en_US` 不会重复入库。编辑时排除自身 id，避免同 key + locale 更新被误判为重复。
- 读取：`refreshCache()` 构建内存快照时也按规范化值建键，历史非规范记录可被正常命中；重复形式在快照内收敛为一条。
- 请求：`I18nFilter` / `I18nInterceptor` 解析出的 Locale 统一规范化；数据库查询先做规范化精确匹配，未命中时只回退一次到该语言码（兼容数据库中按 `zh` / `en` 配置的菜单文案），不再尝试 BCP47 / `Locale.toString()` / 语言码三种格式猜测。

### 6.3 内存快照与刷新

参照前端菜单路由配置的缓存方式，`I18nServiceImpl` 直接维护进程内快照，不再使用 Spring Cache / Redis：

| 项目 | 说明 |
|------|------|
| 缓存结构 | `volatile Map<String, Map<String, String>>`：`messageKey → (规范化 locale → 消息模式)`，整体替换、读取无锁 |
| 预热 | `QueryEngine` 以 `HIGHEST_PRECEDENCE` 先初始化，`I18nServiceImpl.startUp()` 以 `HIGHEST_PRECEDENCE + 1` 紧随其后，全量查询 `flag=1` 记录构建快照；失败只告警，不阻断启动 |
| 读路径 | `findMessage()` 只查内存快照，不访问数据库 |
| 写路径 | 仅通过管理接口修改数据；`handleInsertBeforeCommit()` / `handleUpdateBeforeCommit()` 在事务提交后调用 `refreshCache()` 全量重载（`refreshCacheAfterCommit`） |
| 手动刷新 | `I18nService.refreshCache()` + `POST /private/admin/i18n/message/refresh`，全量重载快照 |
| 多实例 | 快照是进程内缓存；多实例部署需逐实例调用刷新接口，或由调用方广播刷新 |

这样不存在原 cache-aside 的读-写竞态，整体替换也避免读到半加载状态。人工直接改库不会自动生效，必须走刷新接口或重启进程。

编辑接口的 `flag` 支持在 `1` 与 `-1` 之间切换：设为 `-1` 后事务提交、快照重载，该记录即不再参与文案解析。刷新或预热遇到系统异常时保留完整堆栈日志，并通过 `AssertUtil.throwError(() -> ExceptionUtil.newException(e, ...))` 包装后抛出，不直接 `throw e`。

新增/编辑还会校验必填项与 `message_key + message_locale` 唯一性，错误文案 key 为 `i18n.message.empty`、`i18n.message.key.exists`，错误级别为 `USER_INPUT_ERROR`。

### 6.4 日志

| 级别 | 位置 | 日志内容 |
|------|------|----------|
| INFO | `QueryEngine.startUp()` | SQL 引擎初始化完成 / SQL 拦截器数 / 初始化失败异常栈 |
| INFO | `I18nServiceImpl.startUp()` | 预热开始 / 自定义源注册 / 预热完成（消息键数、耗时）/ 失败告警 |
| INFO | `I18nServiceImpl.refreshCache()` | 刷新开始 / 刷新完成（数据库记录、有效记录、跳过记录、消息键、Locale 条目、耗时）/ 失败异常栈 |
| DEBUG | `I18nServiceImpl.refreshCache()` | 完整内存快照 |
| INFO | `handleInsertBeforeCommit()` / `handleUpdateBeforeCommit()` | 写入的 code、locale、value、flag（接入审计支持） |
| INFO | `refreshCacheAfterCommit()` | 事务提交后刷新注册 / 事务已提交开始刷新 / 无事务立即刷新 |
| DEBUG | `I18nUtil.lookupCustom()` / `lookupSpring()` | 每个 key 在 DB / properties 源的命中或未命中，含 key、locale、value |
| DEBUG | `I18nServiceImpl.findMessage()` | DB 源语言级回退命中，含 key、请求 locale、语言码 |
| DEBUG | `ViewController.removeWithRoleAndTranslate()` | 菜单 name / title 的原始 key、当前 locale、最终文案 |

典型输出：

```text
INFO  QueryEngine - SQL QueryEngine 初始化完成，SQL拦截器数=3
INFO  I18nServiceImpl - 国际化消息预热开始（IStartup，紧随 QueryEngine）
INFO  I18nServiceImpl - 国际化消息自定义源已注册
INFO  I18nServiceImpl - 国际化消息缓存刷新开始
INFO  I18nServiceImpl - 国际化消息缓存刷新完成: 数据库记录=42, 有效记录=42, 跳过记录=0, 消息键=18, Locale条目=36, 耗时=17ms
INFO  I18nServiceImpl - 国际化消息预热完成（IStartup，紧随 QueryEngine），消息键数=18, 耗时=18ms
INFO  I18nServiceImpl - 国际化消息新增: code=view.menu.common, locale=zh_CN, value=通用功能
INFO  I18nServiceImpl - 国际化消息缓存刷新已注册到事务提交后执行
INFO  I18nServiceImpl - 事务已提交，开始刷新国际化消息缓存
DEBUG I18nServiceImpl - 国际化消息 DB 源语言级回退命中: key=view.menu.custom, locale=en_US, language=en
DEBUG I18nUtil - 国际化消息 DB 源命中: key=view.menu.common, locale=zh_CN, value=通用功能
DEBUG ViewController - 菜单i18n翻译: field=title, key=view.menu.common, locale=zh_CN, value=通用功能
```

排查数据库中已配置的菜单文案不生效时，把 `com.tbs.common.i18n.I18nUtil`、`com.tbs.app.controller.privates.dev.ViewController` 的日志级别设为 `DEBUG`，即可看到 key 是否被 DB 源命中以及最终下发的文案。

## 7. 管理接口

控制器：`app/src/main/java/com/tbs/app/controller/privates/admin/I18nMessageController.java`。基路径 `private/admin/i18n/message`，继承 `AbstractCrudController<SystemI18nMessageEntity, Long, CommonI18nCriteria>`；所有接口均需登录且账号激活（`@PreAuthorize("@preAuthUtils.accountActived")`），不额外配置权限码。响应统一包装为 `AjaxResult`（`code` / `message` / `data`）。

| 方法 | 路径 | 入参 | `data` 类型 |
|------|------|------|------------|
| GET | `/private/admin/i18n/message/get/{id}` | 路径参数 `id` | `SystemI18nMessageEntity` |
| POST | `/private/admin/i18n/message/save` | `@RequestBody SystemI18nMessageEntity` | `SystemI18nMessageEntity` |
| POST | `/private/admin/i18n/message/delete/{id}` | 路径参数 `id` | `void` |
| POST | `/private/admin/i18n/message/query` | `@RequestBody CommonI18nCriteria`（可空）；query 参数 `pageNum=1`、`pageSize=10` | `PageVO<SystemI18nMessageEntity>` |
| POST | `/private/admin/i18n/message/refresh` | 无 | `void` |

## 8. 前端管理页面

调用链：`views/admin/i18n/index.vue` → `components/I18nMessageAdminView/index.vue` → `api/i18n.js` → 上述后端接口。

| 前端文件 | 职责 |
|----------|------|
| `app-ui-vue/src/views/admin/i18n/index.vue` | 页面容器：渲染 `<i18n-message-admin-view />`，并提供“刷新消息缓存”按钮 |
| `app-ui-vue/src/components/I18nMessageAdminView/index.vue` | 基于 `QuickUseManagementView` 实现列表、搜索、新增、编辑、删除；动态表单 key 为 `i18nMessageSearch` / `i18nMessageAdd` / `i18nMessageEdit`，通过 `formConfigs/setFormConfig` 注入 |
| `app-ui-vue/src/api/i18n.js` | `queryI18nMessages`、`saveI18nMessage`、`deleteI18nMessage`、`refreshI18nMessageCache` 四个 API 封装 |
| `app-ui-vue/src/i18n/zh.js`、`en.js` | `i18nMessage.*` 段提供界面中英文案 |

页面约定：

- 搜索字段：`messageKeyEquals`、`messageLocaleEquals`、`flagEquals`；编辑字段：`messageKey`、`messageLocale`、`messageValue`（textarea）、`flag`。
- 常用 Locale：`zh_CN`、`zh_TW`、`en_US`、`ja_JP`、`ko_KR`，下拉允许直接输入自定义值。
- 状态：`1` 启用、`-1` 禁用，表格中以 `el-tag` 区分展示。
- 删除确认文案：`i18nMessage.confirmDelete`，带消息 key 参数。
- 手动刷新按钮：`i18nMessage.refreshCache`，成功/失败提示分别为 `i18nMessage.cacheRefreshSuccess` / `i18nMessage.cacheRefreshFailed`。按钮只刷新后端快照，不额外清前端缓存。

## 9. 使用方式

后端取文案：

```java
String text = I18nUtil.get("common.success");
String textWithArgs = I18nUtil.get("validation.min.length", new Object[]{8});
String textInLocale = I18nUtil.get("common.success", Locale.US);

AssertUtil.isTrue(condition).i18n("some.business.key", arg).throwIt();
```

前端页面文案：`this.$t('i18nMessage.title')`；切换语言通过更新 cookie `language`，请求头由 axios 拦截器统一携带。

新增静态文案：在对应模块的 `messages-xxx.properties` 与 `messages-xxx_en_US.properties` 中同时添加同名 key。新增或覆盖动态文案：在“国际化消息管理”页面按 `messageKey + messageLocale` 添加记录并置为启用。

把某条动态文案的 `flag` 改为 `-1` 即禁用该语言，事务提交后自动重载快照；英文记录禁用后不会串到数据库中的中文文案，而是按「properties 英文 → properties 默认语言 → key」兜底。直接改库不会自动刷新，需调用 `/private/admin/i18n/message/refresh` 或重启进程。

## 10. 风险处置与部署注意

| 编号 | 风险 | 严重度 | 当前状态 | 详见 |
|------|------|--------|----------|------|
| 10.1 | key 级优先导致 locale 级 fallback 断裂 | 高 | 已修复：按 `(key, locale)` 跨源逐层协商；DB 不参与默认语言兜底 | 6.2 |
| 10.2 | Locale 存储格式靠三种形式猜测匹配 | 中 | 已修复：写入/读取规范化，查询精确匹配 + 单次语言码回退 | 6.2.1 |
| 10.3 | cache-aside 读-写竞态 | 中 | 已消除：改为进程内快照 + 整体替换 + 手动刷新 | 6.3 |
| 10.4 | URL 参数覆盖浏览器语言；`Accept-Language` 协商简化 | 低 | 已配置化开关；`q` 权重与 `q=0` 已按 JDK 语义处理 | 4.1 |
| 10.5 | 目标语言 DB 未启用时串到已启用的中文文案 | 中 | 已修复：移除 DB 默认语言兜底；`flag=-1` 编辑生效并提交后重载 | 6.2、6.3 |

部署注意：

1. 数据库动态消息依赖 `t_system_i18n_message` 表；`I18nService` Bean 在 `app` 模块中无条件注册，部署时需保证该表可用。
2. 当前仓库的 `messages-*.properties` 中未检索到 `i18n.message.empty`、`i18n.message.key.exists` 条目；若数据库也未维护这两个 key，校验异常文案会回退为 key 本身。
3. 国际化消息现在使用进程内快照，不依赖 Redisson Spring Cache；多实例部署时需逐实例调用刷新接口，否则未刷新的实例仍读旧快照。
4. 根 `pom.xml` 的 `<modules>` 未包含 `i18n/i18n-api`、`i18n/i18n-impl`，这两个目录当前仅保留 `target/` 编译产物，不参与构建；本文所述为当前生效的 `app` + `system/default-system-impl` + `shared` 实现。
5. 启动预热依赖顺序：`QueryEngine` 必须保持 `Ordered.HIGHEST_PRECEDENCE`，`I18nServiceImpl` 保持 `HIGHEST_PRECEDENCE + 1`；调整 `StartUpConfig` 的排序逻辑时需保证 QueryEngine 先于 i18n 初始化，否则预热会因 `QueryEngine.getInstance()` 为 null 失败。
