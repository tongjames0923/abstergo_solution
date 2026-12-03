# form-create 接入与旧表单迁移完整方案

## 0. 文档状态与边界

| 项 | 内容 |
|---|---|
| 状态 | 方案已确认，按批次实施；**本期只产出本方案文档，不修改代码、依赖、接口或数据库** |
| 触发需求 | 将项目自定义表单能力的前端渲染与可视化设计接入 form-create，并给出从独立组件设计到旧版本迁移的完整方案 |
| 已确认决策 1 | 渲染器 + 设计器全接入，使用 form-create 体系替换现有 `DynamicForm` 与 `FormEditor` |
| 已确认决策 2 | 后端本期不动；后端存储、接口与 SQL 数据迁移作为后续阶段在本文档中给出设计 |
| 已确认决策 3 | 双轨兼容、逐步迁移：旧配置继续可渲染，新配置走 form-create，按表单/页面分批切换，最终下线旧实现 |
| 已确认决策 4 | 覆盖面为全部：9 个配置键与 3 个业务包装页、`FormCreator`/`FormManager`、数据库存量表单与 SQL 种子数据、文档/i18n/guideline 同步 |
| 编制依据 | `DEVELOPMENT_GUIDELINE.md` 及 `docs/guideline/01/03/04/05`，并由 `abstergo-dev-guideline` 技能约束 |

本方案中的「本期」指前端方案设计与实施准备；「后续阶段」指后端契约、存储与数据迁移，仅设计不实施。凡涉及编译、lint、构建与实机验证，均按总纲交由开发者本人执行，AI 只做静态自检。

## 1. 现状盘点

### 1.1 技术栈与仓库位置

- 前端工程：`app-ui-vue/`；Vue `2.6.10`、Element UI `2.15.14`、Vue Router `3.0.6`、Vuex `3.1.0`、vue-i18n `8.x`、Vue CLI `4.4.4`，构建脚本见 `app-ui-vue/package.json:6-15`。
- 规范锁定 Vue 2，禁止 Vue 3 语法与第二套 UI 框架：`docs/guideline/05-前端开发规范.md:5-15`。
- 全仓精确搜索 `form-create|formCreate|form_create` 为 0 命中，当前无相关依赖、组件或残留代码。
- 仓库当前无前端 lock 文件；实施阶段建议生成并纳入版本管理，以保证第三方版本可复现。

### 1.2 旧配置契约

```js
{
  id, title, expandable, expanded,
  labelWidth, gutter, span,
  props: {},
  responsive: { xs, sm, md, lg, xl },
  fields: [{
    prop, label, type, props,
    itemProps, span, responsive, onChange
  }]
}
```

- 前端渲染契约：`docs/crud-default-capabilities.md:474-524`；配置结构：`app-ui-vue/src/components/DynamicForm/index.vue:57-152,194-220`。
- 后端 DTO：`shared/shared-pojo/src/main/java/com/tbs/shared/pojo/model/view/FormConfig.java:28-117`、`FormField.java:26-60`。
- 后端 `props` 为 `Map<String, Object>`，通过属性表按条目保存（`ViewServiceImpl.java:114-136,166-173`），可承载嵌套对象；但 `FormField` 只持久化 `prop/label/type/props`，`fields[].itemProps/span/responsive/onChange` 与函数型 `onChange` 不会被保存，这是迁移设计必须处理的核心缺口。

### 1.3 调用链

```text
settings.js 配置键
  → UserAdminView / UserManagementView / RoleGroupAdminView
  → QuickUseManagementView（查询区 + 新增/编辑弹窗）
  → DynamicFormWithApi
  → Vuex formConfigs / api/view.js
  → GET /private/view/form/{id}
  → DynamicForm 渲染
```

- 包装器查询区：`app-ui-vue/src/components/QuickUseManagementView/index.vue:31-37,350-359`；弹窗区：`:122-134,308-311,464-499`。
- 三个业务页：`UserAdminView/index.vue:3-18,161,241-249`、`UserManagementView/index.vue:3-18,32,77-85`、`RoleGroupAdminView/index.vue:3-20,79,124-132`。
- 全部 `DynamicForm` 使用点：`DynamicFormWithApi.vue:3-17`、`QuickUseManagementView/index.vue:31-37,122-134`、`FormCreator.vue:42-50`、`FormManager.vue:97-104`。
- `FormEditor` 仅被 `FormCreator.vue:25-29,102-110` 使用。

### 1.4 配置键清单

`app-ui-vue/src/settings.js:4-12`，共 9 个键，对应种子数据 `etc/sql_file/app_system.sql:145-152`：

| 键名 | 值 | 使用状态 |
|---|---:|---|
| `userSearchFormKey` | `'1'` | `UserAdminView` 与 `UserManagementView` 查询区 |
| `userAddFormKey` | `'2'` | 两个用户页面新增弹窗 |
| `userEditFormKey` | `'3'` | 两个用户页面编辑弹窗 |
| `roleSearchFormKey` | `'6'` | 仅定义，未见业务调用 |
| `roleAddFormKey` | `'12'` | 仅定义，未见业务调用 |
| `roleEditFormKey` | `'13'` | 仅定义，未见业务调用 |
| `roleGroupSearchFormKey` | `'14'` | `RoleGroupAdminView` 查询区 |
| `roleGroupAddFormKey` | `'15'` | `RoleGroupAdminView` 新增弹窗 |
| `roleGroupEditFormKey` | `'15'` | 与新增复用同一配置，不是独立表单 |

### 1.5 后端存储与接口（本期不动）

- Controller：`app/src/main/java/com/tbs/app/controller/privates/dev/ViewController.java:48,72-149`，5 个表单端点：`GET /form/{id}`、`GET /listForms`、`POST /saveForm`、`PUT /updateForm/{id}`、`DELETE /form/{id}`。
- 契约：`system/system-api/src/main/java/com/tbs/app/service/view/IViewService.java:13-56`；实现：`system/default-system-impl/src/main/java/com/tbs/app/service/impl/view/ViewServiceImpl.java:50-369,470-524`。
- 5 张表：`dynamic_form_configration`、`form_field_configration`、`form_field_relation`、`property_value`、`property_relation`；结构见 `etc/sql_file/app_system_struct.sql:90-132,153-179`，种子数据见 `etc/sql_file/app_system.sql:143-170`。
- 响应统一 `AjaxResult`；`request.js` 返回完整响应体，业务取 `response.data`（`app-ui-vue/src/api/view.js:3-45`、`docs/crud-default-capabilities.md:724`）。
- 软删除 `flag=-1`（`ViewServiceImpl.java:328-341`），更新时删除旧字段/属性关系后重建（`:272-289`）。
- 动态路由：`app-ui-vue/src/router/index.js:86-108` 用 `require.context('@/views', true, /\.vue$/)` 映射；表单菜单记录见 `etc/sql_file/app_system.sql:2253-2254`，后续版本以整组快照递增形式追加（如 `:2268-2468`），**禁止改写历史版本记录**。

### 1.6 已知偏差（迁移必须兼容）

| 偏差 | 证据 | 迁移处理 |
|---|---|---|
| `DynamicFormWithApi.apiUrl` 默认 `/private/view/getSearchForm` 无后端实现 | `DynamicFormWithApi.vue:99-103`；`docs/crud-default-capabilities.md:715` | 新链路不依赖默认 `apiUrl`，必须传 `configName` 或 `config` |
| 加载/失败/空态文案硬编码中文 | `DynamicFormWithApi.vue:26-27,39,48,61-62`；文档 `:716` | 新组件统一 `$t()`，中英文同步 |
| `DynamicOptions.dictKey` 依赖未注册的 Vuex `dictionaries` | 文档 `:717` | `dictKey` 未注册时以空选项兜底并给出可访问提示，不抛异常 |
| `DynamicOptionsConfig` 的 `method/autoLoad/headers` 等未被消费 | 文档 `:718` | 仅迁移实际生效键，其余保留在 `__fc` 快照，不渲染 |
| Vuex 示例使用 `urlImage`/`custom`，渲染器实际识别 `url-image`/`customComponents` | `FormConfig.js:42-63`；`DynamicForm/index.vue:132-148`；文档 `:719` | 正反两个方向都做别名识别，修正示例但不破坏旧数据 |
| `roleGroupAddFormKey` 与 `roleGroupEditFormKey` 同为 `'15'` | `settings.js:11-12`；文档 `:720` | 转换以配置 ID 为键，仍复用同一条规则，不拆表 |
| `fields[].onChange` 仅 `date-range` 触发 | `DynamicForm/index.vue:392-404`；文档 `:518` | 函数不可序列化，改为事件注册表键并保留旧行为边界 |
| 根 `README.md:32` 宣称表单配置支持版本/回滚，实际只有路由具备 | `ViewController.java:449-479` | 方案不假设后端有表单版本能力；本期靠前端快照与白名单回滚 |

### 1.7 form-create 选型核实

- `@form-create/element-ui`：官方安装文档（`https://www.form-create.com/v2/guide/install.html`）说明 `latest` 为 Vue 2.0 分支、`super` 为 Vue 2.7 分支、`next` 为 Vue 3 分支。本项目 Vue `2.6.10`，采用 `latest` 分支；实施时锁定到具体版本（社区示例不低于 `2.5.x`）。
- Vue2 组件用法：`<form-create v-model="fApi" :rule="rule" :option="option" :value.sync="value" />`，`option.onSubmit(formData, fApi)`（`https://www.form-create.com/v2/guide/start.html`）。
- `fApi` 实例 API：`form`（双向绑定属性）、`validate(callback)`、`formData()`、`getValue(field)`、`setValue(field, value)`、`resetFields()`、`coverValue(formData)`（`https://www.form-create.com/v2/instance.html`）。
- 自定义组件：需先注册 `formCreate.component(name, component)`，或在规则中使用 `component` 配置项；表单组件约定接收 `value`/`disabled` 并发出 `input`（`https://www.form-create.com/v2/guide/custom-component.html`、`custom-form-component.html`）。
- 设计器：`@form-create/designer` 为 MIT（npm 页面确认）；Vue2 版本线存在 `1.3.0`，注册方式 `Vue.use(FcDesigner)` + `Vue.use(FcDesigner.formCreate)`；最新 `3.x` 示例以 Vue3/`element-plus`/`app.use` 为主，不用于本项目。**1.3.0 的 CDN 示例使用 Vue 2.7.16，必须在实施前用 2.6.10 做兼容性验证**；不满足则启用降级方案（新渲染器 + 现有 `FormEditor` 产出规则）。
- 依赖不引入第二套 UI 框架；插件在 `app-ui-vue/src/main.js:21-23` 的 `ElementUI` 注册之后按 Vue2 方式挂载。

## 2. 总体架构

```mermaid
flowchart LR
  A[settings.js 配置键] --> B[QuickUseManagementView]
  B --> C{FormEngineRouter}
  C -->|legacy / 开关关闭 / 异常回退| D[DynamicFormWithApi]
  C -->|fc-v2 且键在白名单| E[FcFormRenderer]
  D --> F[api/view.js]
  E --> F
  F --> G[request.js]
  H[FormCreator] --> I{设计器路由}
  I -->|legacy| J[FormEditor]
  I -->|fc-v2| K[FcFormDesigner]
  K --> L[ruleConverter]
  J --> L
  L --> M[legacyConfig + fcRule]
  M --> F
```

设计原则：

1. **规则模型统一**：新旧配置都先归一为「规则对象」，渲染器只消费规则对象，不感知 API 细节。
2. **双轨适配**：`FormEngineRouter` 是唯一切换点；旧组件保持原 props/events/slots 契约，业务页无需感知引擎差异。
3. **开关先行**：全局开关 + 配置键白名单默认关闭，任何批次可独立回退。
4. **不新增后端契约**：本期通过 `config.props.__fc` 承载版本标记与新规则快照，沿用现有 5 个接口原样保存。
5. **默认能力衔接**：`QuickUseManagementView` 的标准 CRUD 骨架、`request.js`、`ResponsiveMixin` 全部保留；form-create 是用户明确指定的渲染/设计能力替代，替代范围仅限表单字段渲染与设计，不复制列表/分页/弹窗骨架。MR 中需说明该例外。

## 3. 独立组件能力设计

### 3.1 新增文件与职责

| 文件 | 职责 |
|---|---|
| `app-ui-vue/src/components/FormCreate/index.vue` | 独立渲染组件 `FcFormRenderer`：封装 form-create 实例，暴露与 `DynamicForm` 对齐的 props/events/methods/slots |
| `app-ui-vue/src/components/FormCreate/Designer.vue` | 独立设计器组件 `FcFormDesigner`：封装 `fc-designer`，产出 `legacyConfig` 与 `fcRule` 双份结果 |
| `app-ui-vue/src/components/FormCreate/FormEngineRouter.vue` | 双轨路由：按开关、标记与白名单选择引擎，异常回退 legacy |
| `app-ui-vue/src/components/FormCreate/ruleConverter.js` | 旧 `fields[]` ↔ form-create rule 双向转换、标记注入、规则哈希 |
| `app-ui-vue/src/components/FormCreate/customComponents.js` | 自定义组件注册表：`date-range`、`dynamic-options`、`url-image`、`customComponents` 键 |
| `app-ui-vue/src/components/FormCreate/eventRegistry.js` | 事件注册表：把不可序列化的 `onChange` 函数转为可持久化事件键 |
| `app-ui-vue/src/utils/formCreateFlag.js` | 读取 `settings.js` 开关与白名单，提供 `shouldUseFc(configName, config)` |

### 3.2 `FcFormRenderer` 契约

与 `DynamicForm`（`docs/crud-default-capabilities.md:476-504`）保持同构，降低接入成本：

| 类别 | 契约 |
|---|---|
| Props | `config`（规则对象或旧配置）、`value`（Object）、`title`、`formProps`、`customComponents`、`engineOverride`（可选，显式强制引擎） |
| Events | `input(formData)`、`submit(formData)`、`reset`、`expand-change(bool)` |
| Slots | `header`、`before-form`、`after-form`、`actions`、`form-item-${prop}`；`default` 存在时关闭自动布局 |
| Methods | `validate(callback)`、`resetForm()`、`submitForm()`、`getFormData()`、`setFieldValue(prop, value)`、`clearValidate(props)` |
| 内部映射 | `validate` → `fApi.validate(callback)`；`getFormData` → `fApi.formData()`；`setFieldValue` → `fApi.setValue(prop, value)`；`resetForm` → `fApi.resetFields()` + 重置内部快照；`submitForm` → `option.onSubmit` 代理后 `$emit('submit', formData)` |
| 表单外壳 | 保留 `el-card` 头部、折叠动画、已填条件计数；`labelWidth/gutter/span` 映射到 `option.form` 与规则 `col`；`url-image` 仍强制 24 栅格 |
| 提交按钮 | `option.submitBtn = false`、`option.resetBtn = false`，由外层 `actions` 插槽控制，避免与 `QuickUseManagementView` 的按钮重复 |
| 文案 | 头部折叠/展开、已填条件、加载失败等全部 `$t()`；新增 `formEngine.*` 键，中英文同步 |
| 响应式 | 沿用 `ResponsiveMixin` 与 `$bp-phone`/`$bp-tablet`；`col` 的 `xs/sm/md/lg/xl` 继承旧 `span/responsive` 规则；触摸设备不依赖 hover |

### 3.3 `FcFormDesigner` 契约

| 类别 | 契约 |
|---|---|
| Props | `value`（旧配置或规则对象）、`height`、`customComponents`、`menu`（扩展菜单项） |
| Events | `input(payload)`、`change(payload)`、`save(payload)`；`payload = { legacyConfig, fcRule }` |
| Methods | `getData()` 返回 `{ legacyConfig, fcRule }`；`setRule(rule)` 回填；`clear()` 清空 |
| 实现 | 内部 `import FcDesigner from '@form-create/designer'`，组件标签 `<fc-designer ref="designer" />`；`getData()` 统一封装设计器实例的导出 API（方法名在版本锁定后确认并只在此处适配） |
| 扩展 | 将 `dynamic-options`、`url-image` 与已有自定义组件注册进设计器菜单，确保设计出的规则可被渲染器识别 |
| 体积 | 在 `FormCreator.vue` 中用 `() => import('@/components/FormCreate/Designer.vue')` 动态导入，避免进入主包 |
| 双份产出 | `legacyConfig` 走现有 `saveFormConfig/updateFormConfig`；`fcRule` 同时写入 localStorage `formCreatorConfig.__fc`，待后续后端阶段支持 `rule_json` 后切换为服务端写入 |

### 3.4 `FormEngineRouter` 决策顺序

1. 调用方显式传 `engineOverride` 时优先（用于设计器预览/强制验证）。
2. `settings.formCreateEnabled === false` 时走 legacy。
3. `configName` 不在 `settings.formCreateConfigKeys` 白名单时走 legacy。
4. `config.props.__fc.schemaVersion === 'fc-v2' && config.props.__fc.engine === 'form-create'` 时走 fc；否则 legacy。
5. 转换或渲染抛错时，按 `formCreateFallbackOnError`（默认 `true`）回退 legacy，并通过既有错误链提示，不输出大体积配置，不新增 `console.log`。

接入点：`DynamicFormWithApi.vue` 内部把 `DynamicForm` 替换为 `FormEngineRouter`（对外 props/events/slots 不变）；`QuickUseManagementView` 与三个业务页无需改动模板，仅在迁移批次中调整白名单。

## 4. 规则模型与双向转换

### 4.1 规则对象

```js
{
  schemaVersion: 'fc-v2',
  engine: 'form-create',
  id: '1',
  title: '用户查询表单',
  rule: [{
    type: 'input',
    field: 'userName',
    title: '用户名',
    value: undefined,
    props: { size: 'medium' },
    col: { span: 8, xs: 24, sm: 12, md: 8, lg: 8, xl: 6 },
    wrap: {},
    on: {},
    __fc: { itemProps: {}, onChangeKey: '', legacyType: 'input' }
  }],
  option: { submitBtn: false, resetBtn: false, form: {} },
  legacyConfig: { /* 原 fields[] 配置快照，含 props.__fc */ },
  meta: { ruleHash: '...', warnings: [] }
}
```

- `schemaVersion` 与 `engine` 写在 `config.props.__fc` 上，使旧接口原样保存即可携带标记；无标记一律按 legacy 处理。
- `rule` 是 form-create 直接消费的规则数组；`legacyConfig` 是回滚与反向转换的快照。
- `ruleHash` 使用确定性字符串哈希（如 djb2）覆盖 `rule` 的 JSON 序列化结果，用于 Vuex 缓存键 `${id}:${ruleHash}`，不引入加密依赖。

### 4.2 正向映射（legacy → fc）

| 旧字段 | 新规则 | 说明 |
|---|---|---|
| `field.prop` | `rule[].field` | 数据键保持不变，保证提交参数不变 |
| `field.label` | `rule[].title` | 原样映射 |
| `type: 'input'` | `type: 'input'` | `props` 键兼容 kebab/camel 两种写法；`type: 'password'/'textarea'`、`rows` 等仍放在 `props` |
| `type: 'select'` | `type: 'select'` | `props.options` 原样映射；`options` 缺失但有 `dictKey` 时改走 `dynamic-options` 自定义组件 |
| `type: 'date-range'` | `type: 'datePicker'` | `props.type = 'daterange'`；起始/结束占位符、`format`、`value-format` 等原样映射；空值统一为 `[]` |
| `type: 'dynamic-options'` | 自定义组件 `dynamic-options` | `apiUrl/dictKey/options/multiple/filterable/transform` 消费；`method/autoLoad/headers` 等仅留在 `__fc` |
| `type: 'url-image'` | 自定义组件 `url-image` | 强制 `col.span = 24` 及各响应式档位 24；编辑器产出但组件不消费的键留在 `__fc` |
| `customComponents` 的键 | 同名自定义组件规则 | 需先注册；未注册时降级为 `input` 并记录 `meta.warnings`，不再出现空白字段 |
| `type: 'urlImage'/'custom'` | `url-image` / 按注册表查找 | 兼容 Vuex 旧示例偏差；`custom` 无注册时同样降级为 `input` |
| `field.span` / `field.responsive` / `config.responsive` | `rule[].col` | 继承旧优先级：字段级 > 全局 > 默认 24/12/8/8/6；`url-image` 例外强制 24 |
| `field.itemProps` | `rule[].wrap` | 对应 `el-form-item` 属性；字段名按锁定版本的 form-create 文档校验后适配 |
| `field.onChange` | `rule[].on.change` + `__fc.onChangeKey` | 函数不可持久化：通过 `eventRegistry.register(key, fn)` 在运行时还原；签名保持 `(val, formData)`，且仅 `date-range` 语义触发 |
| `config.labelWidth/gutter/expandable/expanded` | `option.form` + 外壳 props | 保留原优先级链（外部 `title` > `config.title` > `config.props.title`） |

### 4.3 反向映射（fc → legacy）

1. `field` → `prop`，`title` → `label`，`props` 剔除 form-create 专用键（`col/wrap/on/validate/__fc/field/title/type/value`）后写回。
2. `datePicker` + `props.type === 'daterange'` → `date-range`；自定义组件按注册表反查为 `dynamic-options`/`url-image` 或原 `customComponents` 键。
3. `col` 还原为 `span` 与 `responsive`；`wrap` 还原为 `itemProps`；`__fc.onChangeKey` 还原为事件键并运行时绑定函数。
4. `__fc.validate` 等新引擎专有字段在 legacy 配置中保留但不参与旧渲染，避免往返丢失。
5. 往返不变量：`fields.length`、`prop` 集合、字段顺序、提交数据键集合必须一致；不一致时阻止保存并提示。

### 4.4 缓存、错误处理与复杂度

- 转换结果按 `id + ruleHash` 缓存在 Vuex `formConfigs`；命中缓存直接读取规则，不重复遍历字段。
- 转换与渲染复杂度 O(字段数)；配置加载沿用现有 Vuex → API 链路，不新增请求。
- 转换失败、未知类型、事件注册缺失均进入 `meta.warnings`，渲染层按 `FormEngineRouter` 第 5 步回退；不抛出未捕获异常，不打印完整配置。

## 5. 分批迁移与回滚

### 5.1 开关设计

在 `app-ui-vue/src/settings.js` 的现有 9 个配置键之后增加：

```js
formCreateEnabled: false,
formCreateConfigKeys: [],
formCreateFallbackOnError: true
```

- 总开关默认关闭，白名单为空：上线首日行为与现状完全一致。
- `formCreateConfigKeys` 存配置 ID 字符串（如 `'14'`），与 `settings.js` 的键值和后端 `dynamic_form_configration.id` 一致。
- 白名单机制保证任一批次可独立回退，无需改后端数据。

### 5.2 迁移批次

| 批次 | 范围 | 关键动作 | 回滚点 |
|---|---|---|---|
| 0 基础设施 | 依赖、插件注册、开关、组件骨架、转换器、事件注册表、i18n 键 | 开关保持关闭，不改变任何页面行为 | 移除依赖与新增文件即可 |
| 1 试点 | `roleGroupSearchFormKey`（`'14'`，查询区，单业务页） | 加入白名单；验证字段数、数据键、提交/重置、异常回退 | 从白名单移除 `'14'` |
| 2 其余查询表单 | `userSearchFormKey`（`'1'`，两个用户页） | 验证 `queryTransformer` 路径与折叠/展开状态 | 从白名单移除 `'1'` |
| 3 新增/编辑表单 | `'2'`、`'3'`、`'15'`（`'15'` 新增与编辑复用） | 验证初始值回填、编辑提交 payload、必填校验；`'6'/'12'/'13'` 为仅定义键，随 `FormManager` 保存按需转换 | 逐个从白名单移除 |
| 4 设计与管理页 | `FormCreator.vue`、`FormManager.vue`、localStorage `formCreatorConfig` | 新设计器双份产出；保留 legacy 设计器切换入口；预览走 `FormEngineRouter` | 切回 legacy 设计器入口；localStorage 备份快照 |
| 5 全量切换 | 全部白名单键 | `formCreateEnabled = true`；旧组件在注释中标注待下线；更新文档/guideline | 关闭总开关即全量回退 |

### 5.3 每批验收点

1. 字段数量与 `prop` 集合与旧配置一致；`date-range` 清空后仍为 `[]`。
2. 查询区提交参数、弹窗新增/编辑 payload 的键集合不变；`QuickUseManagementView` 的 `searchForm` 与 `queryTransformer` 行为不变。
3. 折叠/展开、`reset`、`submit`、`validate` 事件与 `actions` 插槽可用。
4. 加载中、加载失败、空配置、转换失败四种状态文案均走 `$t()`。
5. 五档宽度 375/768/820/992/1440 无横向溢出、无裁切、操作入口可见；`hover: none` 下操作可达。
6. 保存后刷新页面，配置标记与字段仍能正确识别（依赖后端 `props.__fc` 原样持久化）。

### 5.4 文档、i18n 与路由同步

- i18n：在 `app-ui-vue/src/i18n/zh.js:190-191` 与 `en.js:186-187` 附近新增 `formEngine.*` 键（设计器标题、切换入口、转换失败、回退提示等），两份同步；同时修正 `DynamicFormWithApi.vue:26-62` 硬编码文案在新链路中的对应实现。
- 文档：`app-ui-vue/README.md:299-303` 更新组件结构与配置键说明；`docs/crud-default-capabilities.md:708-724` 更新已知偏差状态；`docs/guideline/05-前端开发规范.md:143-154` 补充 form-create 接入边界与双轨过渡说明，并在 `:300` 附近的变更记录追加条目。
- 动态路由：本方案保持 `/form/FormManager.vue`、`/form/FormCreator.vue` 路径不变，因此本期无需改 SQL；若后续新增页面或调整 component 路径，必须新增 `view_route_configration`/`view_route_version` 版本记录，禁止改写 `etc/sql_file/app_system.sql:2253-2254` 等历史版本块。

## 6. 后续阶段：后端存储、接口与历史数据设计（本期不实施）

### 6.1 存储演进

- 在 `DynamicFormConfigrationEntity.java` 增量增加两列：`schema_version`（`legacy`/`fc-v2`，默认 `legacy`）与 `rule_json`（TEXT，存规则对象中的 `rule + option + meta`，不放函数）。列名显式 `@Column(name = "schema_version")`/`@Column(name = "rule_json")`。
- 不新建唯一索引、不加数据库约束；已存在的 `idx_flag`、`idx_title`、`idx_expandable_expanded` 保持不变。只有确实新增按 `schema_version` 的查询时才按 03 分册 3.3.4 增量补索引，并给出可指认的查询依据；删除索引只给建议，不主动 DROP。
- `etc/sql_file/app_system_struct.sql` 按注解同步增量 DDL（新增列），历史数据脚本 `etc/sql_file/app_system.sql` 不就地改写。
- 逻辑删除仍用 `flag`，与 `DynamicFormConfigFlagEnum` 保持一致。

### 6.2 接口演进

- 在 `IViewService` **新增**规则读写契约（如 `getFormRule(Long id)`、`saveFormRule(FormRuleConfig form)`、`updateFormRule(Long id, FormRuleConfig form)`），不修改现有 5 个方法签名或语义；按 03 分册 3.9 对旧契约方法标注 `@Deprecated`，块注释用 `@deprecated` 写明替代方法与计划移除版本。
- `ViewController` 沿用 `BaseController` 与 `@AjaxResponseType`/`@Operation`/`@ApiResponse`/`@Parameter` 组合，新增 `GET /private/view/formRule/{id}`、`POST /private/view/saveFormRule`、`PUT /private/view/updateFormRule/{id}`；旧 5 个表单端点保持可用，前端在新接口全量切换前继续调用旧端点。
- `api/view.js` 新增函数必须带完整 JSDoc，请求仍经 `request.js`；URL 与后端完全一致。
- Service 层双读：`schema_version='fc-v2'` 且 `rule_json` 非空时以 JSON 规则为准；否则从旧 5 表拼装 `FormConfig`。写路径用 `@Transactional(rollbackFor = Exception.class)` 保证规则与旧字段同时成功。
- 新增面向用户的校验错误文案通过 `AssertUtil` 链式断言与 i18n 资源 key，禁止硬编码；同步 `messages-app.properties` 与 `messages-app_en_US.properties`。

### 6.3 历史数据迁移

- **采用懒迁移，不在 Java 端重写转换器**：前端打开旧表单时由 `ruleConverter` 生成规则；保存时通过新接口写入 `rule_json` 并把 `schema_version` 置为 `fc-v2`。这样避免 JS/Java 两套转换逻辑漂移。
- 迁移进度可用只读查询统计：`SELECT id, title FROM dynamic_form_configration WHERE flag IN (0, 1) AND (schema_version IS NULL OR schema_version = 'legacy')`。
- 回填校验：字段数、`prop` 集合、字段顺序、`rule_json` 可解析性；不一致的记录不自动切换，保留 legacy 路径。
- 5 张旧表在迁移期继续写入，作为回滚快照；确认全量切换且稳定后再评估下线，不在本次方案中删除表或字段。
- 种子数据 `etc/sql_file/app_system.sql:145-170` 保持原样；新增默认表单若需规则，另写增量脚本，不改历史 INSERT 块。

## 7. 验收边界与清单

### 7.1 AI 静态自检（本方案交付时执行）

- 对照 `docs/guideline/07-Code-Review检查清单.md` 逐项核查；架构决策与已确认边界一致。
- 方案中的组件契约与 `DynamicForm` 现有 props/events/methods/slots 对齐；转换映射覆盖 1.6 全部偏差。
- 所有新增用户可见文案走 `$t()` 且中英文成对；无 Vue 3 语法、无第二套 UI 框架、无新增 `console.log`。
- 响应式沿用 `ResponsiveMixin` 与 `$bp-*` 断点，未自写 768/992 或监听 resize。
- 后端阶段设计满足 api/impl 拆分、`@Deprecated` 规范、AjaxResult 统一响应、`/private/**` 分区、索引增量与禁唯一索引。

### 7.2 开发者执行（AI 不代做）

- 实施阶段：依赖安装、`npm run lint`、`npm run build:prod`、后端编译（如进入后续阶段）——均标注「待用户自行执行」。
- 运行期：加载/失败/空态/错误码 401/403/500 分支，保存后刷新往返，五档宽度 375/768/820/992/1440 与 `hover: none` 触摸专项——均标注「待人工实机验证」。
- 不新增单元测试/集成测试替代实机验证。

## 8. 风险与待确认项

| 风险/待确认 | 影响 | 处置 |
|---|---|---|
| `@form-create/designer@1.3.0` 在 Vue `2.6.10` 下的兼容性未实测（官方 CDN 示例为 Vue 2.7.16） | 设计器可能无法接入 | 批次 0 先做兼容性验证；失败则启用降级方案：新渲染器 + 现有 `FormEditor` 适配产出规则，并在 MR 与本文档记录差异 |
| 锁定版本的具体 API 名（`fc-designer` 导出方法、`wrap` 字段名）需在实施前按实际包文档核对 | 适配层写错会导致转换失败 | 只在 `Designer.vue` 与 `ruleConverter.js` 内部适配，对外契约不变 |
| 仓库无 lock 文件，依赖版本可能漂移 | 构建不可复现 | 实施时锁定精确版本并生成 lock 文件，纳入版本管理 |
| localStorage `formCreatorConfig.__fc` 可能超过配额 | 设计器双份产出丢失 | 保存前做体积检查与旧备份；超限只保留 `legacyConfig` 并提示 |
| 本期后端零改动，`fields[].itemProps/span/responsive/事件` 只能靠 `props.__fc` 快照持久化 | 属性表行数增加、配置体积增大 | 只序列化实际生效键；`rule_json` 落地后停止双写快照 |
| 三个 `role*FormKey` 仅定义未使用 | 迁移覆盖统计口径不一致 | 列入清单但不作为必迁批次；以实际配置 ID 为准 |
