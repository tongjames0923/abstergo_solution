# xxl-job-mod 模块（artifactId：xxl-job）

基于 XXL-Job 的分布式任务调度集成模块：提供 XXL-Job 执行器的配置与装配、JSON 通用任务执行器（动态发现 `IJsonJobHandler` 处理器）、后台任务批量执行器，以及作为 **async 模块任务调度内核的外部驱动触发器**。

## 目录

- [模块定位](#模块定位)
- [依赖说明](#依赖说明)
- [快速开始](#快速开始)
- [配置参考](#配置参考)
- [JSON 任务执行器](#json-任务执行器)
- [后台任务执行器](#后台任务执行器)
- [async 任务调度外部驱动](#async-任务调度外部驱动)
- [在 XXL-Job 控制台配置任务](#在-xxl-job-控制台配置任务)
- [注意事项](#注意事项)
- [包结构](#包结构)

## 模块定位

| 维度 | 说明 |
| --- | --- |
| 角色层级 | 基础层；桥接 XXL-Job 调度中心与 async 任务调度内核 |
| 核心能力 | 执行器装配、JSON 任务分发、后台任务批量执行、内核外部驱动 |
| XXL-Job | `com.xuxueli:xxl-job-core` 2.4.0 |
| 启用方式 | `@UseXxlJob` 注解（无 `spring.factories`） |

## 依赖说明

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>xxl-job</artifactId>
</dependency>
```

直接依赖：`xxl-job-core`、`common`（Feature/SpringUtil/AssertUtil/IBackgroundJob）、`async`（async 为**可选**依赖，用于 `XxlJobScheduleTrigger` 对接其调度内核）。

> `IBackgroundJob` 位于 `common`（`com.tbs.common.delegate`），非 mq-api；根 pom 中遗留的 `mq-api` 依赖已无代码引用，可随依赖清理一并移除。

> `xxl-job` 即 xxl-job-mod 的 `artifactId`，可直接作为依赖坐标。

## 快速开始

### 1. 启动类标注注解

```java
@SpringBootApplication
@UseXxlJob      // @Import(XxlAutoRegister) + @EnableCommonPack；XxlAutoRegister 扫描 com.tbs.xxl，注册 Feature.XXL_JOB
public class Application { ... }
```

`XxlAutoRegister` 继承 `AbstractAutoBeanRegister`，具备重复 `@UseXxlJob` 去重能力。

### 2. 配置执行器

`XxlJobConfig` 在满足以下条件时自动装配执行器与 JSON 执行器（非自定义 `IXXLJobsConfig` 时从 `tbs.xxl-job.config.*` 读取）：

```yaml
tbs:
  xxl-job:
    enable: true                     # 总开关（必须有，默认关闭）
    enable-json-job-executor: true   # 是否启用 JSON 任务执行器
    background-job-threads: 4        # 后台任务并行线程数（默认 4，非正数回退默认值）
    config:
      admin-address: http://127.0.0.1:9898/xxl-job-admin   # 管理地址（必填，缺失启动抛异常）
      app-name: your-app             # 执行器应用名（可空）
      address: ""                    # 执行器地址（可空）
      ip: ""                         # 执行器 IP（可空）
      port: 9999                     # 执行器端口（可空）
      access-token: your-token       # 调度中心访问令牌（可空）
      log-path: /data/applogs/xxl-job/jobhandler   # 执行器日志路径（可空，自动建目录）
      log-retentions-days: 30        # 日志保存天数（可空）
```

### 3. 定义 JSON 任务处理器

```java
@Component
public class SampleJobHandler implements IJsonJobHandler<SampleParams> {
    @Override public Class<SampleParams> classType() { return SampleParams.class; }
    @Override public String help() { return "示例任务，处理批量数据"; }
    @Override public String handle(SampleParams params) throws Exception {
        // 业务逻辑
        return "处理完成，条数=" + params.getData().size();
    }
}

@Data public class SampleParams {
    private String taskName;
    private List<String> data;
}
```

### 4. 自定义 `IXXLJobsConfig`

若已存在 `IXXLJobsConfig` Bean，配置类不再生成默认实现（`@ConditionalOnMissingBean`），全部从 Bean 读取：

```java
@Bean
public IXXLJobsConfig xxlJobsConfig() {
    return new IXXLJobsConfig() {
        @Override public String adminAddress() { return "http://127.0.0.1:9898/xxl-job-admin"; }
        @Override public String appName() { return "your-app"; }
        @Override public String address() { return ""; }
        @Override public String ip() { return ""; }
        @Override public Integer port() { return null; }
        @Override public String accessToken() { return ""; }
        @Override public String logPath() { return "/data/applogs/xxl-job/jobhandler"; }
        @Override public Integer logRetentionsDays() { return 30; }
    };
}
```

## 配置参考

### `tbs.xxl-job.*`（XxlJobProperty，`@Component` 自动注册）

| 属性 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `enable` | boolean | `false` | 执行器总开关；`true` 才装配 `XxlJobSpringExecutor` 与 `JsonJobExecutor` |
| `enable-json-job-executor` | boolean | `false` | JSON 任务执行器开关（还需 enable=true 生效） |
| `background-job-threads` | Integer | `4` | 后台任务有界并行线程数；`null` 或 `<=0` 回退 4 并告警 |
| `config.admin-address` | String | - | 调度中心地址（**必填**，缺失由 `AssertUtil.hasText` 抛异常） |
| `config.app-name` / `config.address` / `config.ip` / `config.port` | 见说明 | 空/空/空/null | 执行器网络与应用标识，非空才 set 到执行器 |
| `config.access-token` | String | - | 访问令牌，非空才 set |
| `config.log-path` | String | - | 日志路径，非空才 set，**缺失目录自动 mkdirs** |
| `config.log-retentions-days` | Integer | - | 日志保留天数，非空才 set |

装配条件小结：

| Bean | 条件 |
| --- | --- |
| `xxlJobsConfig`（默认 IXXLJobsConfig 实现） | 容器无该 Bean + `tbs.xxl-job.enable=true` |
| `xxlJobSpringExecutor` | 存在 `IXXLJobsConfig` Bean + `enable=true` |
| `runningBackGroundExecutor` | 容器无 `RunningBackGroundExecutor` Bean（无条件属性开关） |
| `jsonJobExecutor` | 存在 `IXXLJobsConfig` Bean + `enable-json-job-executor=true` |

> 注意：即使 `enable=false`，`RunningBackGroundExecutor` 仍会被装配（该 Bean 无 `enable` 属性开关）。

## JSON 任务执行器

`JsonJobExecutor` 是一个 `IStartup`（非传统 `@PostConstruct`），提供三个 `@XxlJob` 入口，统一经 XXL-Job 调用：

| Handler | 作用 |
| --- | --- |
| `jsonJobHandler` | 通用 JSON 任务入口：解析 `ExecuteInfo` → 按 `method` 查 `IJsonJobHandler` → `paramConvert` 参数 → `handle` 执行。找不到 method 调 `XxlJobHelper.handleFail`；异常 catch 后记日志 + handleFail |
| `available` | 列出已注册的全部 handler（methodName + helpText），JSON 序列化输出 |
| `help_json` | 输出示例 `ExecuteInfo`（含 method 占位 demoMethodName 与 params 演示），引导配置格式 |

`IJsonJobHandler<T>`：

```java
public interface IJsonJobHandler<T> {
    Class<? extends T> classType();                          // 参数类型，paramConvert 目标
    default String help() { return ""; }                     // 帮助文案
    default T paramConvert(Map mp) {                         // 默认：JSON 反序列化到 classType()
        return JsonUtils.parseObject(JsonUtils.toJSONString(mp), this.classType());
    }
    String handle(T params) throws Exception;                // 业务处理
}
```

`ExecuteInfo`（任务入参模型）：`method`（要调用的 handler Bean 名）+ `params`（原始 Map，由 handler 反序列化）。

**注册时机**：`JsonJobExecutor` 实现 `IStartup.startUp()`，启动时经 `SpringUtil.getBeansOfType(IJsonJobHandler.class)` 拉取容器内全部 handler，key 为 Bean 名。因此 handler 需是 Spring Bean。

## 后台任务执行器

`RunningBackGroundExecutor` 提供单个 XXL-Job 入口，用于统一发现并批量驱动 `IBackgroundJob`：

| Handler | 作用 |
| --- | --- |
| `runningBackGroundJobHandler` | 经 common 注册中心聚合本地 Spring 与 Dubbo 远端的 `IBackgroundJob`，按 `name()` + 坐标（business/version）去重（同键本地优先），以固定大小线程池有界并行执行；单任务异常隔离，整批完成后返回 |

### 发现与执行机制

- **统一发现**：容器存在 `IRegistryCenter` 时遍历全部贡献者调用 `getAllInstanceByTypeAndBusinessAndVersion(IBackgroundJob.class, null, null)`，`SpringRegisterContributor` 本地在前、`DubboRegisterContributor` 远端在后；未接入注册中心（开关关闭或无 Bean）时回退 `SpringUtil.getBeansByTypeSafe(IBackgroundJob.class)` 本地扫描。
- **Dubbo 远端枚举（`IBackgroundJob` 专属）**：
  - 注册中心查询使用 `interface + category=providers + group=* + version=*` 通配，保证任意 `group/version` 下导出的任务提供者都能被列出；Nacos 等注册中心不会把空 `group/version` 当通配，因此通配参数必不可少；
  - 对普通接口仍按坐标合并为一个集群引用（同坐标由 Dubbo 负载均衡选一台）；对 `IBackgroundJob` 则按提供者 URL **逐个实例建立直连引用**（直连 `host:port` + 该 URL 的 `group/version`），同组多实例不再合并成一个集群引用；
  - 枚举时每个实例实现 `IRouteMeta` 就调用一次 `getMeta()`（远端即一次 RPC），读取实例自述的 `business/version/classFullName`；非空字段覆盖 URL 坐标，异常时按空坐标退化并告警。
- **去重与异常隔离**：按 `name()` + 坐标去重，同键重复项记录来源/坐标/实现类告警并跳过；不同坐标视为不同任务/实例副本分别执行。单贡献者发现失败、单任务执行异常只记录日志，不影响其他任务。本地 Bean 与自身远端同坐标时本地优先，跳过远程重复项。
- **有界并行**：线程池大小取 `tbs.xxl-job.background-job-threads`（默认 4，非正数回退 4）；线程池随 Bean 生命周期复用，销毁时等待在途任务结束，超时后强制关闭。每个任务在子线程执行并返回结果对象，`XxlJobHelper.log` 统一由 handler 线程汇总写入（子线程无 `XxlJobContext` ThreadLocal）。
- **引用生命周期**：发现快照非空 5 秒、空快照 1 秒刷新；提供者下线后先登记缺失，超过 30 秒宽限期（大于单次 RPC 超时）在后续发现刷新中销毁并移出缓存；注册中心瞬断（发现失败）时跳过回收，避免误清理在途引用；进程停机由 `destroy()` 统一兜底释放。

### 业务服务接入约定（周期任务）

其他业务服务**无需引入 `xxl-job` 与 `async`**，只需依赖 `common` 与 Dubbo，并启用 `@EnableDubbo`：

```java
@DubboService(group = "your-app.PushDispatchJob", version = "1.0")
public class PushDispatchBackgroundJob implements IBackgroundJob {
    @Override public String name() { return "PushDispatchJob"; }
    @Override public String description() { return "推送消息分发"; }
    @Override public void execute() { /* 周期任务逻辑 */ }
}
```

- **坐标**：普通接口提供者用 `@DubboService(group/version)` 声明坐标；`IBackgroundJob` 最终坐标以 `getMeta()` 自述为准，`@DubboService(group = "任务类型")` 只承担服务分组（group 只允许字母/数字/`-`/`_`/`.`）。多实例场景无需把实例标识编进 group。
- **逐实例批量任务**：本地缓冲刷库等每个实例都必须执行的任务，在 `getMeta()` 中返回携带实例标识的 `business`（如 `任务名.<nodeId>`，nodeId 统一来自框架级 `DistributedIdentityProperty` / `tbs.node-id`，默认按 `应用名.主机.端口` 自动生成）；`name()` 保持任务类型即可，调度器按 `name()` + `business` 区分所有实例副本并分别调用。横向扩容后新实例以新地址/端口自动生成新标识，下次发现即可被纳入批量触发，无需改任何配置。
- **单机单次任务**：希望一个坐标下只执行一台的普通周期任务，使用固定 `group/version` 且不覆盖 `getMeta()`（默认 business 为 `backgroundJob` + `name()`）；同坐标多实例由 Dubbo 负载均衡选一台。
- **命名冲突**：同一服务多个任务需可区分的 `name()` 或 `business`；同 `name()` + 同坐标的重复项保留先命中（本地优先）项并告警。
- **幂等与重试**：注册中心 Dubbo 引用设置 `retries=0`，失败不自动重试，避免周期任务重复执行；提供者需自行保证幂等。
- **不远程暴露**：`XxlJobScheduleTrigger` 仅在接入 async 内核的服务本地作为触发适配器，不注册为 Dubbo 服务。

典型用途：多个业务服务只实现并注册 `IBackgroundJob` 提供者，由一个全量服务在 XXL-Job 控制台配置 cron 触发 `runningBackGroundJobHandler` 集中驱动，避免各服务重复引入调度组件或自建周期线程池；由 `mq-db` 自动装配的 `MqSendFlushBackgroundJob`（group=`mqSendFlush`，`business=mqSendFlush.<实例标识>`）与日志服务的 `logFlushJob`（group=`logFlush`，`business=logFlush.<实例标识>`）均按此机制被逐实例批量调用。

## async 任务调度外部驱动

`XxlJobScheduleTrigger`（位于 `com.tbs.schedule.xxl` 包）同时实现 common 的 `IBackgroundJob` 与 async 的 `ScheduleTrigger`，是 async 调度内核的**外部驱动触发器**：

- `name()` = `xxl-job-trigger`，`description()` = "xxl-job 外部调度驱动"；
- `start(Tickable)` 仅缓存内核视图，`stop()`/`wakeup()` 为**空实现**（外部调度模式不持有线程/信号量）；
- `execute()` 由 XXL-Job 调度中心按 cron 触发，单次调用被驱动内核的 `tick()` 执行一轮到期任务派发（区别于 async 内置的 `LocalThreadScheduleTrigger` 自启轮询循环）。

这是 async `tbs.schedule.*` 策略选 `job` 时的调度源。`IBackgroundJob` 由 common 提供，该触发器注册为 Bean 后即可被 `RunningBackGroundExecutor` 周期性驱动。

## 在 XXL-Job 控制台配置任务

1. **登录 XXL-Job 控制台**，创建执行器，应用名为配置的 `app-name`；
2. **创建任务**：
   - 自定义 JSON 任务 → 任务 Handler 填 `jsonJobHandler`，任务参数：
     ```json
     {"method": "sampleJobHandler", "params": {"taskName": "demo", "data": ["a","b"], "batchSize": 10}}
     ```
   - 后台任务批量驱动 → 任务 Handler 填 `runningBackGroundJobHandler`；
   - 查看已注册 handler → Handler 填 `available` / `help_json`。

## 注意事项

1. **`@UseXxlJob` 组合 `@EnableCommonPack`**：会一并启用 common 模块。
2. **`enable` 属性没有默认开关**：`@ConditionalOnProperty(... matchIfMissing=false)`，**必须显式 `tbs.xxl-job.enable=true`** 才装配执行器与 JSON 执行器。
3. **`admin-address` 缺失会阻断启动**：`xxlJobSpringExecutor` Bean 中 `AssertUtil.hasText(config.adminAddress(), "管理器地址不能为空")`。
4. **handler 必须注册为 Spring Bean**：`JsonJobExecutor` 在 `startUp()`（`IStartup` 时机）扫描容器，非 Bean 的 `IJsonJobHandler` 不会被发现；晚于该时机动态注册的 Bean 不会自动重扫。
5. **`RunningBackGroundExecutor` 不受 `enable` 控制**：即使 `enable=false` 也装配该 Bean（无条件属性开关）；但其 `@XxlJob` 仍需执行器就绪才被调度中心发现。
6. **`paramConvert` 依赖 Map→对象 JSON 转换**：`ExecuteInfo.params` 为原始 `Map`，默认按 `classType()` 反序列化；`JsonUtils` 来自 common。
7. **任务异常全部落入 `handleFail`**：`jsonJobHandler` 外层 catch 异常后 `handleFail`，不向上抛出。
8. **`XxlJobScheduleTrigger` 为外部驱动模式**：若同时启用 async 内置本地触发器会造成重复驱动，需按 async `tbs.schedule.embedded-trigger` 等策略正确选择单一驱动。
9. **日志路径目录自动创建**：配置了 `log-path` 且目录不存在时，装配时自动 `mkdirs`，避免 `XxlJobFileAppender` 写日志抛 IOException。
10. **`IBackgroundJob` 批量执行是有界并行的**：默认 4 线程，可通过 `tbs.xxl-job.background-job-threads` 调整；任务数量多时按批次排队，handler 等待整批完成后返回。
11. **注册中心开关关闭时降级本地扫描**：`tbs.common.object-provider.enable=false` 或容器无 `IRegistryCenter` 时，`RunningBackGroundExecutor` 只执行本地 Spring 容器内的 `IBackgroundJob`，不会拉取远端提供者。

## 包结构

```
com.tbs.xxl
├── annotation/          @UseXxlJob（启用入口，@Import(XxlAutoRegister) + @EnableCommonPack）
├── api/                 IXXLJobsConfig（执行器配置契约）、IJsonJobHandler（JSON 任务处理器泛型契约）
├── config/              XxlAutoRegister（扫描 com.tbs.xxl，注册 Feature.XXL_JOB）、
│   │                    XxlJobConfig（装配执行器/JSON/后台执行器）
│   └── property/        XxlJobProperty（tbs.xxl-job）、XxlJobConfigForm（config 嵌套表单）
├── executor/            JsonJobExecutor（JSON 任务入口，IStartup）、
│   │                    RunningBackGroundExecutor（后台任务聚合发现与有界并行执行）
└── model/               ExecuteInfo（任务入参：method + params）

com.tbs.schedule.xxl
└── XxlJobScheduleTrigger    （async 调度内核的 xxl-job 外部驱动触发器）
```
