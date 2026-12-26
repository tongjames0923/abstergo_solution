# 多来源路由、跨服务实例全量枚举与数据处理器（ITableDataHandler）

> 用途：说明如何用同一套“坐标 + 来源贡献者”机制，让**本地 Spring Bean 与远端 Dubbo 微服务实例**统一被发现、寻址和全量枚举；以及如何用 `ITableDataHandler` 跨微服务盘点数据处理器并完成 CSV 导入/处理与模板下载。
> 适用读者：需要同一接口多实现切换、跨服务实例盘点、统一导入处理器或自定义 CSV 数据处理的二开开发者与第三方接入者。
> 前置：了解 [架构与开发规范说明 第 1 章](../architecture-and-development-guide.md#1-整体架构与关键路径)；本地已启动主应用（[2-后端启动](./02-backend-start.md)）。
> 读完能做到：用 `IRouteMeta` + `@RoutingRef` 实现按 `business`/`version` 寻址本地或远端实现；用 `IRegistryCenter` / 贡献者探针做跨来源全量实例盘点；实现或复用 `ITableDataHandler` 并完成 CSV 上传解析、处理器选项查询、ID 校验与样例模板下载。
> 事实基线：`ITableDataHandler`、`IRouteMeta`、`@RoutingRef`、`IRegistryCenter`、`TableDataHandlerRegistry`、`PrivateDataHandleController`、`UserImportDataHandler`、`RemoteTableDataOperator`、`PublicTestController` 及 [多来源路由使用指南](../object-provider-usage-guide.md)、[注册中心实现指南](../registry-center-implementation-guide.md)（最后核对：2026-12-26）。
> 范围边界：本文只讲接入与使用，深入实现原理/扩展点见 [多来源路由使用指南](../object-provider-usage-guide.md) 与 [注册中心实现指南](../registry-center-implementation-guide.md)；探针接口与演示数据仅本地验证，生产需按安全与权限策略控制。

## 0. 先对齐名称：没有 `IDataHandler` / `@RouteMeta`，对应物是这些

当前仓库源码中：

- 数据处理器接口叫 **`ITableDataHandler`**（不是 `IDataHandler`），位于 `com.tbs.common.data`；
- 实例元信息叫 **`IRouteMeta`**，是一个带默认方法 `getMeta()` 的**接口**（不是 `@RouteMeta` 注解）；实现它返回 `InstanceMeta`（`business`、`version`、`classFullName`、`nodeId`）；
- 字段注入注解叫 **`@RoutingRef`**（`com.tbs.common.provider.annotation`），用于把某个接口字段按坐标装成跨来源代理；当前 provider 包没有 `@RouteMeta` 注解。

| 你可能熟悉的名字 | 当前项目对应物 | 作用 |
|------------------|----------------|------|
| `IDataHandler` / 处理器 | [`ITableDataHandler`](../../common/src/main/java/com/tbs/common/data/ITableDataHandler.java) + `TableData` | 处理表格数据（CSV 上传解析后） |
| `@RouteMeta` / 坐标声明 | [`IRouteMeta.getMeta()`](../../common/src/main/java/com/tbs/common/provider/IRouteMeta.java) 返回 `InstanceMeta`；Dubbo 侧 `@DubboService(group/version)` | 为实例声明 `business` / `version` 坐标 |
| 注入/选择注解 | [`@RoutingRef`](../../common/src/main/java/com/tbs/common/provider/annotation/RoutingRef.java) | 按坐标注入本地/远端统一代理 |
| 微服务全量查询/实例盘点 | [`IRegistryCenter`](../../common/src/main/java/com/tbs/common/provider/IRegistryCenter.java) + `IRegisterContributor` 链（`spring` / `dubbo`） | 遍历全部来源、枚举全部实例、取首命中 |
| 处理器全量清单 | `TableDataHandlerRegistry#getAllHandlers()` | 跨本地/远端枚举全部 `ITableDataHandler` |

## 1. 多来源路由与跨来源实例全量枚举

一句话：**同一个接口，本地 Spring Bean 与 Dubbo 远端实例都能被找到、按坐标选中、像普通字段一样调用；也能按来源逐个盘点全部实例。**

### 1.1 典型场景

| 场景 | 是否适合 |
|------|----------|
| 同一接口既有本地实现，也有 `@DubboService` 远端实现，希望本地优先、远端兜底 | 适合 |
| 同一接口多套实现，按业务分区（如地区/租户）或版本切换 | 适合，把坐标写进 `IRouteMeta` 或 Dubbo `group/version` |
| 需要运行时枚举某接口在各来源的全部实例（巡检/路由管理/批量任务） | 适合，走 `IRegistryCenter` 或贡献者探针 |
| 缺提供者必须立刻报错，不能静默返回 `null` | 适合，`@RoutingRef(noProvider = ErrorThrowNoProviderHandler.class)` |
| 要求提供者上下线毫秒级推送、事务性调用、离线必达 | 不适合；本能力只管“拿到谁”，不保证事务/送达语义 |

### 1.2 坐标从哪来（最容易踩坑）

| 来源 | `business` 来源 | `version` 来源 |
|------|-----------------|----------------|
| 本地 Spring Bean | 实现类覆写 `IRouteMeta#getMeta()` 的 `setBusiness(...)`（不实现时为 `null`） | 同上 `setVersion(...)` |
| Dubbo 远端提供者 | 提供者 URL 的 `group`（`@DubboService(group = ...)`）；若远端实现类同时实现 `IRouteMeta`，枚举时调用一次 `getMeta()` RPC，返回的**非空** `business/version/classFullName` 覆盖 URL 坐标 | URL 的 `version`，同样可被非空 `getMeta()` 覆盖 |

本地实现示例：

```java
import com.tbs.common.provider.IRouteMeta;
import com.tbs.common.provider.vo.InstanceMeta;
import org.springframework.stereotype.Component;

@Component
public class LocalPriceService implements IPriceService, IRouteMeta {
    @Override
    public InstanceMeta getMeta() {
        return new InstanceMeta().setBusiness("north").setVersion("1.0");
    }
}
```

远端提供者示例：

```java
@DubboService(group = "north", version = "1.0")
public class RemotePriceServiceImpl implements IPriceService {
}
```

必须记住：

1. 本地与远端坐标值要完全一致，否则它们只是两个不同坐标，不会互相兜底；
2. 本地实现未实现 `IRouteMeta` → 坐标全为 `null`；此时 `@RoutingRef` 写了 `business`/`version` 就永远不命中；
3. 远端实例实现 `IRouteMeta` 时，每次枚举都会对该实例发起一次 `getMeta()`（远端为一次 RPC），异常时按空坐标退化并告警；
4. 需要逐实例区分/批量触发（如按实例刷库的后台任务），远端 `getMeta()` 应返回实例级唯一坐标（结合 `tbs.node-id`/`DistributedIdentityProperty` 生成 `nodeId`）。

### 1.3 用法一：`@RoutingRef` 字段注入（推荐）

只需标注接口字段，**不要再叠加 `@Resource` / `@DubboReference`**（装配器在 Bean 初始化前直接写入字段，叠加会被覆盖）：

```java
import com.tbs.common.provider.annotation.RoutingRef;
import com.tbs.common.provider.impl.ErrorThrowNoProviderHandler;

@RoutingRef(business = "north", version = "1.0",
    noProvider = ErrorThrowNoProviderHandler.class)
private IPriceService priceService;
```

| 属性 | 默认 | 说明 |
|------|------|------|
| `business` | `""`（不约束） | 业务分区坐标；支持 `${...}` 占位符经容器 `Environment` 解析 |
| `version` | `""`（不约束） | 发布版本坐标；支持 `${...}` |
| `coordinator` | `IRouteCoordinator.Default.class` | 对来源检出候选做最终裁决（如包前缀条件）；优先取容器内同类型 Bean，缺失则反射无参构造 |
| `noProvider` | `LoggingNoProviderHandler.class` | 未命中处理；默认打 warn 并让代理返回 `null`（基本类型返回默认值），`ErrorThrowNoProviderHandler` 抛带接口与坐标的 i18n 业务异常 |

约束与语义：

- 字段类型必须是**接口**；**不能是 `final` 字段**；静态字段会被写入但所有实例共享同一代理，不建议；
- 命中时请求转发到当前实例（异常拆包装后原样抛出）；每次调用都重新按坐标取实例，**代理不缓存实例**，实例被替换/下线后下一次调用即生效；
- `toString` / `hashCode` / `equals` 本地应答，不触发寻址；
- 真实用例：`SystemDataDicController` 上对 `IDataDicService` 的注入（见 [object-provider-usage-guide.md](../object-provider-usage-guide.md) 第 3.1 节）。

### 1.4 用法二：编程式全量枚举（`IRegistryCenter`）

需要遍历全部来源或做运行时判断时，注入 `IRegistryCenter`：

```java
@Resource
private IRegistryCenter registryCenter;

// 取首命中（与 @RoutingRef 同一算法）
InstanceProxy proxy = registryCenter.getInstanceProxy(IPriceService.class, "north", "1.0", null);
IPriceService service = proxy == null ? null : (IPriceService) proxy.getInstance();

// 逐来源全量盘点（绕过协调器，逐个看）
for (IRegisterContributor contributor : registryCenter.getAllContributors()) {
    List<InstanceProxy> instances =
        contributor.getAllInstanceByTypeAndBusinessAndVersion(IPriceService.class, null, null);
    String source = contributor.getContributorId(); // "spring" / "dubbo"
}
```

- 贡献者链顺序即来源优先级：本地 `spring` 在前、远端 `dubbo` 在后；首个命中即返回，本地命中时不会触发远端调用；
- `InstanceProxy` 可读取：`getInstance()`（返回 `Object`，按接口强转）、`getBusiness()`、`getVersion()`、`getInterfaceFullName()`、`getTargetTypeFullName()`、`getContributor()`、`getRegistryCenter()`；
- `coordinator` 传 `null` 等价全部接受；来源内部多实例的负载均衡由贡献者/ Dubbo 处理。

### 1.5 全量盘点探针与配置开关

本地可用贡献者探针验证来源链和全量实例盘点结果：

```bash
# 默认 type 为 com.tbs.common.data.ITableDataHandler；也可传任意接口全限定名
curl 'http://127.0.0.1:8083/public/provider/contributors?type=com.tbs.common.data.ITableDataHandler&business=&version='
```

- 响应 `data` 包含 `contributorIds`、每个来源的 `count`/`instances`（`targetTypeFullName`、`business`、`version`、来源）以及 `centerHit`（首命中详情）；
- 该接口位于 `PublicTestController`，受 `app.gateway.enable-test-controller` 控制（当前本地 `application.yml` 为 `pub`，即启用；生产按环境关闭/限制）；
- 探针会真实触发 Dubbo 引用构建与远端 `getMeta()` 调用，只用于排查验证，不要高频调用或作为业务接口依赖。

配置项（`tbs.common.object-provider.*`）：

| 配置 | 默认 | 说明 |
|------|------|------|
| `tbs.common.object-provider.enable` | `true` | 总开关：控制注册中心、贡献者、装配器与默认协调器；关闭后 `@RoutingRef` 字段保持 `null`，依赖 `IRegistryCenter` 的类启动失败 |
| `tbs.common.object-provider.dubbo-discovery-enabled` | `true` | 仅控制 Dubbo 远端来源；设为 `false` 只剩本地 Spring 来源，寻址自动降级本地 |
| `dubbo-timeout`、`dubbo-discovery-refresh-millis` | 属性已定义 | 当前实现未接线（使用内部常量），改超时/刷新间隔需改常量或补接线，详见 [object-provider-usage-guide.md 第 7 节](../object-provider-usage-guide.md#七配置项) |

> 注意：远端来源无变更推送事件，快照缓存空结果约 1 秒、非空约 5 秒；因此提供者刚上线/下线可能存在秒级延迟。

## 2. 微服务数据处理器：`ITableDataHandler` 与 CSV 处理

### 2.1 接口定义与内置实现

[`ITableDataHandler`](../../common/src/main/java/com/tbs/common/data/ITableDataHandler.java) 继承 `IRouteMeta`，提供：

| 方法 | 说明 |
|------|------|
| `String getId()` | 处理器唯一 ID，也是默认 `business` 坐标（接口默认 `getMeta()` 设为 `getId()`） |
| `String getName()` | 展示名称（可走 i18n） |
| `void handle(TableData table)` | 处理解析后的表格数据；返回 `void`，处理结果由外层 `POST /handle/csv` 返回解析后的 `TableData`（不是 handler 返回值） |
| `default TableData getTemplate()` | 返回导入示例模板；默认 `null` 表示不提供模板，前端下载模板时会提示不存在 |

- [`TableData` / `TableDataOperators`](../../common/src/main/java/com/tbs/common/data/TableDataOperators.java)：`TableData` 表示列定义与行单元格；`TableDataOperators` 提供无状态纯函数 `summary(table)`、`numericStats(table)`、`sampleRows(table, limit)`，可组合使用；
- 内置实现（真实样例可作模板）：

| 实现 | 位置/来源 | ID | 说明 |
|------|-----------|----|------|
| [`SimpleJsonLogDataHandler`](../../app/src/main/java/com/tbs/app/service/SimpleJsonLogDataHandler.java) | 本地 Spring Bean（app） | `SimpleJsonLogDataHandler` | 将表格数据序列化为 JSON 输出日志 |
| [`UserImportDataHandler`](../../app/src/main/java/com/tbs/app/service/UserImportDataHandler.java) | 本地 Spring Bean（app） | `UserImportDataHandler` | 用户 CSV 导入：必需列 `userName`、`nickName`；可选 `password`、`remark`、`deptId`、`flag`；整批同事务，失败回滚；提供示例模板 |
| [`RemoteTableDataOperator`](../../logging/logging-impl/src/main/java/com/tbs/logging/impl/RemoteTableDataOperator.java) | 远端 Dubbo 服务（`logging-impl` 的 `LoggingServiceConfig` 以 `@DubboService` 导出 `ITableDataHandler`） | `RemoteTableDataOperator` | 远程把结构摘要、数值列统计、行采样结果输出到日志服务；覆写 `getMeta()` 为 `business="remote"`、`version="1.0"`、`classFullName` |

### 2.2 处理器选择层：跨来源全量盘点与按 ID 选用

[`TableDataHandlerRegistry`](../../system/default-system-impl/src/main/java/com/tbs/app/data/TableDataHandlerRegistry.java) 是数据处理器选择层：

| 方法 | 行为 |
|------|------|
| `getAllHandlers()` | 遍历每个 `IRegisterContributor` 的 `getAllInstanceByTypeAndBusinessAndVersion(ITableDataHandler.class, null, null)`，合并本地与远端全部处理器（本地在前、远端在后） |
| `getHandler(id)` | **先按坐标寻址**：`registryCenter.getInstanceProxy(ITableDataHandler.class, id, null, null)`（即 `business=id`）；未命中再回退到 `getAllHandlers()` 按 `getId()` 匹配 |
| `getHandlerSource(id)` | 返回命中来源贡献者标识（`spring` 本地 / `dubbo` 远程）；未命中的 `available=false` |

> 兜底回退的必要性：内置远端 `RemoteTableDataOperator` 把自己的坐标写成 `business="remote"` 而不是 `getId()`（`"RemoteTableDataOperator"`），纯坐标寻址找不到，需要按 `getId()` 枚举兜底；新增远端处理器如把 `business` 设为自身 ID，可更高效命中。

### 2.3 HTTP 接口与前端入口

控制器：[`PrivateDataHandleController`](../../app/src/main/java/com/tbs/app/controller/privates/PrivateDataHandleController.java)，基路径 `/private/data`，均需登录且账号激活（`@PreAuthorize("@preAuthUtils.accountActived")`）；如需细粒度权限点，按项目权限治理登记 API 权限（type=3）。

| 方法 | 路径 | 入参/出参 | 说明 |
|------|------|-----------|------|
| GET | `/private/data/handler/list` | 返回 `[{id, name}]`（`HandlerOptionVO`） | 返回注册中心内全部本地+远端处理器选项，供下拉选择 |
| GET | `/private/data/handler/validate/{handlerId}` | `{available, source}`（`HandlerValidateVO`） | 校验自定义 handlerId 是否可用，`source` 为 `spring`/`dubbo` 或 `null` |
| POST | `/private/data/handle/csv/{handlerId}` | `multipart/form-data`，字段名 `file`；`data` 为解析后的 `TableData` | CSV 经 `CsvTableDataAdapter` 解析为 `TableData` → 调用命中 handler 的 `handle(table)` → 返回解析后的表格数据 |
| GET | `/private/data/handler/template/{handlerId}` | 原始 CSV 附件字节流（非 `AjaxResult`）；文件名 `{handlerId}-template.csv` | 下载 handler 的 `getTemplate()` 生成的示例模板；无模板时报错 |

前端入口：`app-ui-vue/src/components/DataHandleUpload/`（`DataHandlePanel` 完整面板、`PresetHandlerUploader` 预置处理器上传、`ResultDataTable` 结果筛选展示），API 封装在 [`src/api/data-handle.js`](../../app-ui-vue/src/api/data-handle.js)。`PresetHandlerUploader` 只需传 `handlerId` 即直接调用 `POST /private/data/handle/csv/{handlerId}`，可在业务页面内嵌固定导入入口。

**curl 快速验证**（先按 [4-首个 API 调用](./04-first-api-call.md) 登录取得 `<token>`）：

```bash
# 1. 全量处理器选项（本地 + 远端）
curl http://127.0.0.1:8083/private/data/handler/list -H 'Authorization: <token>'

# 2. 校验指定处理器 ID 是否存在及来源
curl http://127.0.0.1:8083/private/data/handler/validate/UserImportDataHandler \
  -H 'Authorization: <token>'

# 3. 下载内置示例模板（也可在页面点击下载）
curl -OJ http://127.0.0.1:8083/private/data/handler/template/UserImportDataHandler \
  -H 'Authorization: <token>'

# 4. 上传 CSV 交给处理器（示例文件按模板准备；示例数据仅本地测试）
curl -X POST http://127.0.0.1:8083/private/data/handle/csv/SimpleJsonLogDataHandler \
  -H 'Authorization: <token>' \
  -F 'file=@demo.csv'
```

> 第 1 步响应应能看到本地 `SimpleJsonLogDataHandler`/`UserImportDataHandler`；启动日志服务（[2-后端启动：可选服务](./02-backend-start.md)）并确保其注册到同一 Nacos 后，应还能看到远端 `RemoteTableDataOperator`。若看不到，按 [1.5 节探针](#15-全量盘点探针与配置开关)与 [object-provider-usage-guide.md 第 8 节](../object-provider-usage-guide.md#八可观测性贡献者探针)检查来源链。

### 2.4 实现自己的数据处理器

本地处理器只需实现 `ITableDataHandler` 并注册为 Spring Bean：

```java
import com.tbs.common.data.ITableDataHandler;
import com.tbs.common.data.TableDataOperators;
import com.tbs.common.data.structs.TableData;
import com.tbs.common.error.AssertUtil;
import com.tbs.common.error.ErrorLevelEnum;
import com.tbs.common.i18n.I18nUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

@Slf4j
@Component
public class MyImportDataHandler implements ITableDataHandler {

    @Override
    public String getId() {
        return "MyImportDataHandler"; // 保持稳定，调用方/前端可能已按该 ID 配置
    }

    @Override
    public String getName() {
        return I18nUtil.get("my.module.import.handler.name"); // 中英文两份资源同步
    }

    @Override
    public void handle(TableData table) {
        AssertUtil.isTrue(table == null || table.getRows() == null || table.getRows().isEmpty())
            .i18n("data.handler.table.noRows")
            .errorLevel(ErrorLevelEnum.USER_INPUT_ERROR).throwIt();
        // 以 CSV 列名/列序号映射业务字段，逐行校验后用 Service 保存（事务放 Service 或本方法边界内）
        log.info("{}", TableDataOperators.summary(table));
    }

    @Override
    public TableData getTemplate() {
        return TableData.builder()
            .tableName(getName())
            .addColumn("code", 0)
            .addColumn("name", 1)
            .addRow(java.util.Arrays.asList("A001", "示例"), 0)
            .build();
    }
}
```

要点：

- 处理逻辑校验走 `AssertUtil` + i18n（参考 `UserImportDataHandler`），不要依赖表结构/数据库约束兜底；
- `getTemplate()` 返回列名与示例行一致的 `TableData`，前端通过 `/handler/template/{handlerId}` 下载；不覆写则视为不提供；
- 追加/修改/删除页面文案与 i18n key 时同步中英文资源；
- 跨进程处理器：在提供者模块用 `@Bean` + `@DubboService` 导出 `ITableDataHandler`（参考 `LoggingServiceConfig#remoteTableDataOperator`），提供者注册到同一 Nacos 后即进入 `TableDataHandlerRegistry#getAllHandlers()`；注意非本地实现的 `getMeta()` 建议返回 `business/version/classFullName`，并保证 `getId()` 与业务选择语义一致；
- 涉及处理器 ID 变更/禁用时评估历史任务与前端配置，`handlerId` 建议不可变。

### 2.5 适用边界

- **适合**：CSV 批量导入/数据校验/日志采样/跨服务统一处理器（如日志服务的远程统计处理器）；
- **不适合**：通用分页查询接口（应写业务 Controller+Service/`QueryEngine`）、需要流式处理超大文件的场景（当前 `TableData` 为解析后的内存表格）、事务性跨服务补偿（handler 内部需自行设计幂等/事务边界）；
- **与泛化 API 的区别**：泛化 API 把**单个 Dubbo 方法**配置成 HTTP 接口；`ITableDataHandler` 是**表格数据处理契约**，用于跨来源盘点处理器并处理 CSV 数据。两者都依赖 `IRouteMeta`/注册中心或 Dubbo 坐标，但用途不同，不要混用。

## 3. 验收清单与检查题

### 验收清单

- [ ] 用 `@RoutingRef` 注入的接口字段在本地/远端来源存在时能正常调用，字段不是 `final` 且未叠加 `@Resource`/`@DubboReference`。
- [ ] `business`/`version` 与提供者坐标一致；远端未实现 `IRouteMeta` 时坐标来自 `@DubboService(group/version)`。
- [ ] 需要“缺提供者立刻报错”的字段改用 `ErrorThrowNoProviderHandler`，不再默默返回 `null`。
- [ ] `/public/provider/contributors` 能看到 `spring`/`dubbo` 来源与增量实例；确认探针仅在需要的环境启用。
- [ ] `/private/data/handler/list` 能列出本地与远端处理器；自定义 handler 的 `getId/getName/handle/getTemplate` 符合契约。
- [ ] CSV 上传返回解析后的 `TableData`，错误分支返回统一 `AjaxResult`；模板下载返回 CSV 附件。
- [ ] 已按 [07-Code-Review检查清单](../guideline/07-Code-Review检查清单.md) 完成静态核对；运行期结果与远端连通性由开发者实机验证。

### 检查题

问题：项目中可以直接写 `@RouteMeta` 注解声明实例坐标吗？
答案：当前仓库没有 `@RouteMeta` 注解；实例坐标通过实现 `IRouteMeta#getMeta()` 返回 `InstanceMeta`（本地）或 `@DubboService(group/version)`（远端）声明，字段装配用 `@RoutingRef`。
为什么：`IRouteMeta` 是接口，贡献者和注册中心读取 `getMeta()` 获取坐标；`@RoutingRef` 是字段注入注解，两者职责不同。

问题：某处理器已通过 `@DubboService` 导出，为什么 `/private/data/handler/list` 看不到它？
答案：先确认提供者是否注册到同一 Nacos、应用是否开启 `tbs.common.object-provider.enable` 与 `dubbo-discovery-enabled`，再看探针 `dubbo` 来源的 `count` 与错误信息。
为什么：`TableDataHandlerRegistry#getAllHandlers()` 通过 `IRegistryCenter` 遍历全部贡献者，Dubbo 远端来源被开关关闭、未注册或查询失败时不会出现在选项列表。

问题：`@RoutingRef` 字段为 `null`，但应用启动没有报错，为什么？
答案：默认 `noProvider=LoggingNoProviderHandler` 只打 warn 并返回 `null`；也可能是总开关关闭、本地实现未实现 `IRouteMeta` 导致坐标不匹配，或 `business` 写错。
为什么：代理不缓存实例且按坐标查询，本地来源未自述坐标就没有可匹配坐标；故障应使用 `ErrorThrowNoProviderHandler` 或贡献者探针定位。
