# mq-mod 模块（artifactId：mq）

消息中间件能力聚合模块，提供**厂商无关的 MQ v2 契约层**（`mq-api`）：记录驱动消费模型（Record-Driven Consumption）的全部接口、VO、状态枚举、异常信号、负载转换契约，以及开箱即用的**纯内存基本实现**。各具体 MQ 厂商实现模块（如 `rabbitmq-mod`）基于本模块契约落地发送/消费能力；本模块自身不依赖任何 MQ 厂商 SDK。

> v2 完整设计说明（动机 / 分层 / 链路 / 取舍 / 待闭环清单）见 [docs/mq-v2-design-outline.md](../docs/mq-v2-design-outline.md)，本 README 是面向使用者的契约速查与接入指南。

## 目录

- [模块定位](#模块定位)
- [核心理念](#核心理念)
- [子模块说明](#子模块说明)
- [架构设计](#架构设计)
- [契约速查](#契约速查)
- [记录模型（主记录 + 消费台账 + 发送记录）](#记录模型主记录--消费台账--发送记录)
- [消息发送（IMqMessageProducer）](#消息发送imqmessageproducer)
- [负载转换（IMqMessagePayloadConverter）](#负载转换imqmessagepayloadconverter)
- [内存基本实现（com.tbs.mq.v2.impl）](#内存基本实现comtbsmqv2impl)
- [快速开始](#快速开始)
- [消息头约定（MqHeaderConstants）](#消息头约定mqheaderconstants)
- [扩展指南](#扩展指南)
- [注意事项](#注意事项)
- [包结构](#包结构)

## 模块定位

| 维度 | 说明 |
| --- | --- |
| 角色层级 | 契约层（`mq-api`），与厂商实现模块解耦 |
| 核心能力 | v2 记录驱动消费模型：收发契约、记录模型（主记录 + 消费台账 + 发送记录）、消息级单飞、消费者路由、负载格式转换 |
| 依赖 | 仅 `common`（无任何 MQ 厂商 SDK；测试依赖 junit-jupiter） |
| 启用方式 | 契约层**无启用注解**、无 `spring.factories`；协作层 Bean 由使用方（厂商模块或业务 config）装配，见[快速开始](#快速开始) |

## 核心理念

- **不信任厂商，信任记录**：消息只有建档成功才允许向厂商确认投递；此后一切恢复（重试、回灌、人工补消费）只从记录出发，不再回到厂商队列。
- **唯一依赖厂商能力的位置**：建档失败时的 nak 兜底（消息尚未被体系接纳，只有厂商能救它）；其余环节失败一律不回退到厂商重投。
- **投递可靠性与消费可靠性分层承载**：消息主记录管"消息有没有进体系"，消费台账管"每个消费者有没有消费成功"，两层各司其职、互不覆盖。
- **厂商通道退化为纯传输层**：死信、重投、排查全部基于自建落库记录，每个消费者的消费进度独立可查、可单独重试。

## 子模块说明

`mq-mod` 为 `packaging=pom` 的聚合 POM（**不可作为依赖引入**），其下有两个子模块：

| 子模块 | artifactId | 说明 |
| --- | --- | --- |
| mq-api | `mq-api` | v2 契约层：收发/记录/抢占/路由/转换全部接口 + 内存基本实现 |
| mq-db | `mq-db` | v2 记录器 DB 实现：`com.tbs.mq.db.DbMqRecorder`（主记录 + 消费台账 + 发送记录三表，记录会话 commit 映射 Spring 本地事务；引入即自动装配） |

依赖坐标：

```xml
<dependency>
    <groupId>com.tbs</groupId>
    <artifactId>mq-api</artifactId>
</dependency>
```

## 架构设计

消费链路按**三段协作**拆分，`AbstractMqContext` 只是装配门面（待处理队列 + 处理线程 + 生命周期）：

```
厂商容器线程（如 RabbitMQ Listener）
  │  AbstractMqContext.messageReceived(List<R>)
  ▼
接收段 IMqMessageReceiver.receive(context, …)
  │  逐条组装 VO（genMessageId + resolveBusinessId + getPayload）→ 校验
  │  → recorder.record 批量建档（逐条按 messageId 配对，缺席按失败处理）
  │  ├─ 建档成功 → 进内存待处理队列 → onInqueueSuccess(ack) 结清厂商投递
  │  └─ 建档失败 → onInqueueFail(nak) 拒收（唯一依赖厂商能力的位置）
  ▼
处理段 AbstractMqContext 主循环（独立线程 loop）
  │  poll → monopolizer.monopolize（消息级单飞，失败即跳过；处理中语义由独占锁表达，主记录不落中间态）
  │  → 记录会话 session（一条消息处理尝试一个会话，写入仅登记、commit 才提交）：
  │      → 分发段 IMqMessageProcessor.process：按负载类型查 IConsumerRegistry（业务消费，不占存储事务/连接）
  │          · 无消费者 → 抛可重试 MqConsumeException → 走异常分支
  │          · 有消费者 → 逐个 IMqConsumer.consume 各自计时捕获，构建 SUCCESS/FAIL 台账行
  │      → recordConsume（台账行）+ updateFlag(PROCESSED)
  │      业务异常 → 会话内改登记 errorFlag → commit 写 FAILED 留痕
  │      → commit 一次提交；commit 失败 → 回滚并记日志（状态由滞留 RECEIVED 扫描与重放兜底）
  │  finally：release
  ▼
重试段（规划中的外部扫描组件，尚未落地）
     FAILED 主记录整体重放 / FAIL 台账行按 consumeId 单消费者回灌
     全程不碰厂商队列；死信 = 超上限终态记录，留痕不删除
```

生产段与传输层对称独立：业务组装 `MqMessageOutcomeVO` 信封 → `IMqMessageProducer`（厂商实现）按 `payloadFormat` 选转换器序列化投递 → 消费端接收段按同一格式还原。生产段外包发送结果记录装饰器 `RecordingMqMessageProducer`：投递前不再预建档，投递返回后按结果记录 SENT / SEND_FAILED（DB 版为 insert-only 流水）；发送记录当前仅留痕，补发与对账组件尚未接入。

## 契约速查

| 类型 | 角色 |
|------|------|
| `IMqContext<R,T>` / `AbstractMqContext<R,T>` | 消费上下文门面（队列级环境 + 处理线程），作用域身份 `getContextId()`、记录器声明 `getRecorderId()`（记录器注册表按此解析，缺失即启动失败）；厂商子类实现 `ackMessage`/`nakMessage` 确认语义 |
| `IMqMessageReceiver<R,T>` / `AbstractMqMessageReceiver` | 接收段 `receive(context,…)`：组装·校验·批量建档·按 messageId 配对·ack/nak 回调 |
| `IMqMessageProcessor<R,T>` / `AbstractMqMessageProcessor` | 分发段 `process(context,…)`：按负载类型广播消费，构建 SUCCESS/FAIL 台账行 |
| `IMqRecorder<R,T>` | 可靠性真源：主记录建档/回查 + 打开记录会话 + 发送结果记录（`updateSend`/`getSend`），身份 `getRecorderId()`；消费侧方法以 `context` 为首参（队列级作用域），处理段写操作经记录会话提交 |
| `IMqRecordSession<R,T>` | 处理段记录会话：一条消息处理尝试对应一个会话（`openSession(context)` 打开），`updateFlag`/`errorFlag`/`recordConsume` 仅登记操作，`commit` 按实现方存储能力一次提交，`rollback` 丢弃未提交操作并关闭；commit 前不得向存储写入或占用存储事务/连接 |
| `IMqRecorderRegistry` / `SimpleMqRecorderRegistry` | 记录器注册中心：按记录器ID解析容器内 `IMqRecorder` Bean；未注册即抛断言异常（启动失败），不静默回落 |
| `IMqMessageMonopolizer` | 消息级单飞抢占：`monopolize(context, message)` / `release(context, message)` |
| `IMqConsumer<T>` | 业务消费者：`businessId()` + `consumeId()`（台账身份键）+ `consume(T)`（**必须幂等**，失败抛 `MqConsumeException` 声明 retryFlag，禁止触碰厂商确认） |
| `IConsumerRegistry` | 按负载类型的消费者路由表：`register` / `unregister` / `getConsumers` |
| `IMqMessageProducer` | 厂商无关发送契约：`send(MqMessageOutcomeVO)` |
| `IMqMessagePayloadConverter` | 负载 ⇄ 字节双向转换契约：`payloadFormat()` + `convert(T,Class)` / `convert(byte[],Class)` |
| `MqPayloadConverterRegistry` | 按 `payloadFormat` 路由转换器（默认格式 `json`，已移除 v1 JDK 格式），收发两端共用 |
| `MqMessageVO<R,T>` / `MqMessageIncomeVO<R,T>` / `MqConsumeVO<T>` / `MqRecordVO<T>` / `MqSendRecordVO<T>` | 主记录 / 接收段流入消息 / 台账行 / 建档逐条结果 / 发送记录 |
| `MqMessageStatusEnum` / `MqMessageConsumeStatusEnum` / `MqSendStatusEnum` | 主记录状态机（RECEIVED/PROCESSED/FAILED，处理中由单飞锁表达不落中间态）/ 台账成败（SUCCESS/FAIL）/ 发送记录状态（PENDING/SENT/SEND_FAILED） |
| `MqConsumeException` | 消费失败信号：携带 `consumeId`/`businessId`/`retryFlag`，提供 `retryable`/`discard`/`*I18n` 工厂 |

泛型含义：`R` = 厂商原始消息类型（仅留档，供排查与重放）；`T extends Serializable` = 业务负载类型（消费者唯一接触面）。传输层与业务层在接收段一次性切开。

## 记录模型（主记录 + 消费台账 + 发送记录）

| 层 | 承载方法 | 身份键 | 状态 | 职责 |
|----|----------|--------|------|------|
| 消息主记录 | `record` / 会话 `updateFlag`·`errorFlag` / `get` | contextId + nodeId + messageId（三元业务身份键） | RECEIVED → PROCESSED / FAILED（处理中语义由单飞锁表达，不落中间态） | 投递可靠性真源：建档、终态留痕 |
| 消费台账 | 会话 `recordConsume` | contextId + nodeId + messageId（三元业务身份键，写入前判重；consumeId 细分同一消息的多消费者行） | SUCCESS / FAIL（+ 起止时间 + 异常） | 消费可靠性依据：逐消费者事后结果，重试扫描的回灌目标来源 |
| 发送记录 | `updateSend` / `getSend` | messageId（不带上下文作用域） | SENT / SEND_FAILED（投递后记录结果，无预建档） | 生产端留痕：与主记录同 messageId 关联，供对账“已发送未消费” |

- 主记录 **PROCESSED = 分发完成，不等于全员消费成功**；单消费者失败只留 FAIL 台账，不中断其他消费者、不改变主记录终态。
- 主记录不落 `PROCESSING` 中间态：处理中的独占语义由单飞锁表达（Redis 实现带租约、崩溃自动释放）；一条消息最终只落 `PROCESSED` 或 `FAILED`。
- 台账是**事后记录**（分发完成后一次性批量落库），不是事前任务表——因此进程分发中途崩溃时台账未写、主记录滞留 `RECEIVED`，恢复靠滞留 `RECEIVED` 扫描 + 整体重放，**消费者必须幂等**。
- 发送记录在投递后按结果记录（`updateSend`）：DB 版为 insert-only 流水，每次结果追加一行，同 messageId 可多条、`getSend` 取最新；内存/Redis 版按 `messageId` 覆盖为最新结果（Redis 以记录维度分布式锁串行化）；发送记录 SENT 仅代表厂商客户端正常返回，不代表 broker 确认（publisher confirm 未接入）。
- 发送记录当前**仅留痕**：无补发、无扫描枚举接口（契约层只提供按 messageId 点查），超期记录按实现方保留策略淘汰（内存/Redis 均为 SEND_FAILED 7 天，SENT 3 天；DB 版流水只保留 messageId + 结果状态，不保存发送内容/路由元信息/时间线/失败摘要——收到的消息内容由消费主记录承载）。
- 处理段写操作统一经 `IMqRecordSession` 提交：一条消息处理尝试一个会话，业务分发期间的台账/终态（或 FAILED 留痕）都在同一会话登记并 commit 一次；写入只在 commit 时提交，业务消费不在存储事务/锁内。内存会话 commit 时统一生效、rollback 真正丢弃；Redis 会话按登记顺序逐条落库、无跨键事务（commit 中断时已执行部分无法回滚，由滞留扫描与重放兜底）；DB 实现可在 commit 内用 Spring 事务一次写入全部登记操作。契约层不暴露事务管理器与事务ID。

## 消息发送（IMqMessageProducer）

业务组装 `MqMessageOutcomeVO` 信封后调用 `send`：

| 信封字段 | 语义 |
|----------|------|
| `topic` / `routeKey` | 投递目标（RabbitMQ 落地为交换机 / 路由键） |
| `messageId` | 消费端建档去重的记录主键；为空由厂商发送实现发号 |
| `businessId` | 业务标识，消费端 `resolveBusinessId` 读取（缺省回落 messageId） |
| `payload` / `payloadType` / `payloadFormat` | 业务负载及其类型与序列化格式标识，消费端据此选转换器精确还原 |
| `headers` | 自定义消息头，随厂商消息属性一并写出 |

## 负载转换（IMqMessagePayloadConverter）

v2 摆脱厂商消息转换器（如 Spring AMQP `SerializerMessageConverter`），负载序列化由自建契约承担：

- 实现声明唯一 `payloadFormat()` 标识（默认 `JsonMqPayloadConverter` → `"json"`，委托 common `ITransformer`，默认 Bean 为 `TypedPayloadTransformer`：内部类型化载荷 profile，非 final/强制白名单对象套 `{type,payload}` 信封、String 等 raw 值保持普通 JSON、旧普通 JSON 兼容读取，详见 [类型化载荷序列化能力说明](../docs/typed-payload-serialization-guide.md)）；已移除 v1 JDK 转换器，接收端强制要求 payloadType/payloadFormat；
- 发送端按信封 `payloadFormat` 经 `MqPayloadConverterRegistry.resolve(...)` 选定实现序列化，接收端严格按同一头选定实现反序列化，两端对称；缺失 `payloadType`/`payloadFormat` 按系统错误拒绝，不保留 v1 或 JDK 兜底；
- 容器内全部 `IMqMessagePayloadConverter` Bean 会被注册表自动汇集，新增格式只需注册新 Bean；Rabbit 侧按 Bean 名称覆盖 `jsonMqPayloadConverter`。

## 内存基本实现（com.tbs.mq.v2.impl）

协作层三个契约提供纯 JDK 并发的内存实现，**单机 / 开发 / 自检开箱即用**（进程重启即清空；集群与持久化需换 DB/Redis 实现）：

| 实现 | 契约 | 要点 |
|------|------|------|
| `InMemoryMqRecorder` | `IMqRecorder` | 主记录按 `contextId` 作用域隔离；`record` 以 `putIfAbsent` 幂等去重（重复 messageId 保留首条仍回成功，空 messageId 拒收）；`openSession` 返回内存会话（写入暂存至 commit 统一生效、rollback 丢弃未提交写入）；发送记录 `updateSend` 直接写入/覆盖最新结果，`getSend` 读时按保留期淘汰（SEND_FAILED 7 天，SENT 3 天） |
| `InMemoryMqMessageMonopolizer` | `IMqMessageMonopolizer` | 以 `contextId#nodeId#messageId` 三元为占有键，并发 Set 原子 `add` 实现进程内单飞互斥 |
| `InMemoryConsumerRegistry` | `IConsumerRegistry` | 以负载 Class 为路由键，`CopyOnWriteArrayList` 承载多消费者，未注册回空集合 |

自检 `InMemoryImplTest` 覆盖建档 / 去重 / 作用域隔离 / 单飞互斥 / 路由增删。

生产级 Redis 落地已在 `redis-mod` 提供：`com.tbs.redis.mq.RedisMqRecorder`（主记录 + 台账 + 失败留痕 + 发送记录落 Redis）与 `com.tbs.redis.mq.RedisMqMessageMonopolizer`（Redisson 带租约分布式单飞），装配后契约层与各段代码零改动（见 [redis-mod README 第 9 节](../redis-mod/README.md)）。`IConsumerRegistry` 存的是本地消费者实例，不支持也无必要 Redis 化。

DB 版记录器已由 `mq-mod/mq-db` 提供：`com.tbs.mq.db.DbMqRecorder`（记录器ID 10003），主记录表 `mq_message_record`、消费台账表 `mq_consume_record`、发送记录流水表 `mq_send_record`（insert-only，仅 messageId + 状态）；记录会话 `commit` 通过 `TransactionUtil` 开启 Spring 本地事务一次性提交登记操作，`rollback` 丢弃未提交操作；payload/headers 采用 JDK 序列化 + Base64 文本落库，异常转字符串摘要。发送记录走本地缓冲批量刷库（满 500 条由记录器触发，未满批由 `IBackgroundJob` 实现 `MqSendFlushBackgroundJob` 外部调度触发批量插入，批失败降级逐条；进程崩溃可能丢失未刷出记录，发送记录仅作留痕、核心可靠性在消费侧），`getSend` 先倒序查缓冲再按主键倒序回查最新流水。使用方式：宿主引入 `mq-db` 依赖即自动装配（无需开关配置），把 `com.tbs.mq.db.entity` 加入 `jkit.sql.auto.packages`（或执行 `etc/sql_file/mq_record.sql` 建表），上下文 `getRecorderId()` 声明 10003 即可；按约定不提供管理/列表/扫描查询接口。

`mq-db` 同时自动装配 `MqSendFlushBackgroundJob`：以 `@DubboService(group = "mqSendFlush")` 导出为 `IBackgroundJob`（实现类 `com.tbs.mq.db.config.MqSendFlushBackgroundJob`，`name()="mqSendFlush"`），其 `getMeta()` 返回实例级 `business = mqSendFlush.<nodeId>`，`nodeId` 统一来自框架级 `DistributedIdentityProperty`（`tbs.node-id`，默认按「应用名 + 主机标识 + 端口」自动生成；主机依次取 `HOSTNAME` / `COMPUTERNAME` / `spring.cloud.client.ip-address` / 本机主机名，端口依次取 `server.port` / `dubbo.protocol.port` / 进程号，非法字符替换为 `_`），`@PreDestroy` 时兜底刷尽缓冲。集中调度器（`RunningBackGroundExecutor`）经注册中心按实例发现后逐台调用，横向扩容新实例自动获得新实例标识并被纳入批量触发，无需修改任何 Dubbo group 或任务名配置；该任务与业务服务的日志刷库任务（`LoggingServiceConfig#logFlushJob`，group=`logFlush`）互不冲突。

`mq-db` 还自动装配 `MqRecordCleanBackgroundJob`（`@DubboService(group = "mqRecordClean")`，`name()="mqRecordClean"`，`business = mqRecordClean.<nodeId>`），在 `execute()` 内按 `tbs.mq.clean.clean-interval-millis`（默认 1 天，非正数按 1 天）自行节流并驱动容器内全部 `IMqRecorder.clean(availableTime)`；`availableTime` 优先取 `tbs.mq.clean.available-time`，否则按 `tbs.mq.clean.retention-days`（默认 7 天）计算。内存/DB 已实现清理（DB 发送流水整表删除），`RedisMqRecorder` 当前未覆写 `clean()`（走空实现，依赖 TTL/归档键过期）。

## 快速开始

以下装配形态与 `app` 模块 `CdcV2ConsumerConfig`（CDC 消费链路）一致：协作者全部 `@Bean` 集中装配（实现类本身不加 `@Component`，装配选择权留给使用方；app 的 CDC/广播链路与 logging 服务的日志链路记录器均为 DB 实现 `mq-db`，抢占器为 Redis 实现）。上下文必须声明 `getRecorderId()`，且容器内存在记录器ID匹配的 `IMqRecorder` Bean，否则上下文启动阶段解析记录器失败即启动失败。

```java
@Configuration
public class MyConsumerConfig {

    @Bean
    public IMqRecorder<Message, MyEvent> myRecorder() {
        return new InMemoryMqRecorder<>();
    }

    @Bean
    public IMqMessageMonopolizer myMonopolizer() {
        return new InMemoryMqMessageMonopolizer();
    }

    @Bean
    public IConsumerRegistry myConsumerRegistry() {
        return new InMemoryConsumerRegistry();
    }

    // 接收段/分发段薄壳：只绑定 <传输类型, 负载类型> 泛型，编排由父类承担
    // （RabbitMQ 侧为 RabbitMqMessageReceiver<T> / RabbitMqMessageProcessor<T>，见 rabbitmq-mod README）

    @Bean
    public IMqConsumer<MyEvent> myEventConsumer(IConsumerRegistry registry) {
        MyEventConsumer consumer = new MyEventConsumer();
        registry.register(consumer, MyEvent.class);   // 创建即注册，供分发段按负载类型回查
        return consumer;
    }

    @Bean
    @DependsOn("myEventConsumer")                     // 保证注册先于消费启动
    public MyRabbitMqContext myContext() {
        return new MyRabbitMqContext();               // RabbitMqContext<MyEvent> 子类，见 rabbitmq-mod
    }
}
```

上下文子类必须声明上下文ID与记录器ID（记录器ID与容器内 `IMqRecorder` Bean 的 `getRecorderId()` 一致）：

```java
public class MyRabbitMqContext extends RabbitMqContext<MyEvent> {

    @Override
    public Long getContextId() { return 20099L; }

    @Override
    public Long getRecorderId() { return 10001L; }   // InMemoryMqRecorder 默认记录器ID

    @Override
    public Class<MyEvent> getMessagePayloadType() { return MyEvent.class; }

    @Override
    protected MqConsumerProperties getMqConsumerProperties() {
        return MqConsumerProperties.builder("my.queue").build();
    }
}
```

消费者实现：

```java
public class MyEventConsumer implements IMqConsumer<MyEvent> {

    @Override
    public String businessId() { return "my-business"; }

    @Override
    public Integer consumeId() { return 1; }           // 同一负载类型内全局唯一

    @Override
    public void consume(MyEvent message) throws MqConsumeException {
        // 必须幂等：同一条消息可能因整体重放被多次投递
        // 失败时抛 MqConsumeException.retryable(...) / .discard(...) 声明可否重试
    }
}
```

发送侧注入 `IMqMessageProducer`（由厂商模块装配，RabbitMQ 侧 `@EnableRabbitMq` 即得）：

```java
@Resource
IMqMessageProducer mqMessageProducer;

public void publish(MyEvent event) {
    MqMessageOutcomeVO<MyEvent> envelope = MqMessageOutcomeVO.<MyEvent>builder()
        .topic("tbs.demo").routeKey("demo.event").payload(event).build();
    mqMessageProducer.send(envelope);
}
```

## 消息头约定（MqHeaderConstants）

| 常量 | 头名 | 用途 |
|------|------|------|
| `BUSINESS_ID` | `businessId` | 消费端 `resolveBusinessId` 读取的业务标识 |
| `PAYLOAD_FORMAT` | `payloadFormat` | 负载序列化格式标识（收发两端选定同一转换器） |
| `PAYLOAD_TYPE` | `payloadType` | 负载类全名，接收端还原目标类型 |
| `RETRY_COUNT` / `FIRST_FAIL_TIME` | `x-retry-count` / `x-first-fail-time` | v1 重投递遗留头，v2 链路不再写入/消费 |

## 扩展指南

1. **接入新 MQ 厂商**：继承 `AbstractMqContext<R,T>` 实现 `ackMessage`/`nakMessage`（确认语义唯一厂商相关点）与 `getMessageType`；按厂商容器提供接收入口；再落地绑定 `<R,T>` 的 `IMqMessageReceiver` / `IMqMessageProcessor` 子类与 `IMqMessageProducer` 实现。参照 `rabbitmq-mod` 的 `com.tbs.rabbitmq.v2` 包（现成范本）。
2. **生产级存储**：实现 `IMqRecorder`（DB 主记录 + 台账 + 发送记录三张表）、`IMqMessageMonopolizer`（分布式单飞，如 Redis）、`IConsumerRegistry`，替换内存 Bean 即可，契约层代码零改动。DB 版可在 `openSession` 返回的会话内用 Spring 事务（`@Transactional` 不适用跨方法编排，建议 `TransactionTemplate`/`TransactionUtil` 包住 commit/rollback）承载“台账落库 + 状态推进”的原子提交。Redis 版记录器与分布式单飞已由 `redis-mod` 提供（`com.tbs.redis.mq`），DB 版已由 `mq-mod/mq-db` 提供（`com.tbs.mq.db.DbMqRecorder`，记录器ID 10003）；表结构已同步 `etc/sql_file/mq_record.sql`，重试扫描/回灌组件尚未落地（见设计大纲 §7.2 待闭环清单）。
3. **新负载格式**：注册 `IMqMessagePayloadConverter` Bean（声明新 `payloadFormat()`），`MqPayloadConverterRegistry` 自动汇集接管。

## 注意事项

1. **消费者必须幂等**：台账为事后记录，分发中途崩溃恢复依赖整体重放，重复投递是设计内行为。
2. **协作层 Bean 需自行装配**：契约层无启用注解、无自动配置；内存实现适合单机/开发，生产环境应换用 `redis-mod` 的 Redis 实现或 `mq-mod/mq-db` 的 DB 实现，否则进程重启记录即丢、v2 可靠性承诺不成立。
3. **记录器必须显式声明**：上下文通过 `getRecorderId()` 声明所需记录器ID，注册表（`IMqRecorderRegistry`）按ID解析容器内 `IMqRecorder` Bean；未注册即启动失败（不再静默回落内存记录器），因此宿主必须声明记录器 Bean 且记录器ID匹配；发送装饰器要求容器内 `IMqRecorder` Bean 唯一。
4. **重试扫描与回灌尚未落地**：FAILED/FAIL 记录的自动重放是规划中的独立组件（不内嵌于记录层），当前版本消费失败仅留痕。
5. **发送记录仅留痕**：无补发、无扫描枚举接口，SENT 不代表 broker 确认；补发/对账组件接入前，发送失败需由业务侧自行处理。
6. **消费者不得触碰厂商确认**：`consume(T)` 只收负载、不给 context，ack/nak 语义止于传输层，这是"消费环节无厂商确认"原则的结构性保证。
7. **`consumeId` 全局唯一规划**：台账以 `contextId + nodeId + messageId` 为三元身份键，consumeId 细分同一消息的多消费者行，同一负载类型内新增消费者须分配不冲突的 id。

## 包结构

```
mq-mod/
└── mq-api/                                    # v2 契约层（com.tbs.mq，零厂商依赖）
    └── src/main/java/com/tbs/mq/
        ├── constants/                 MqHeaderConstants（消息头约定）
        ├── util/                      MqInstanceIdUtil（已 @Deprecated，委托 DistributedIdentityUtil；实例标识统一取 tbs.node-id）
        └── v2/
            ├── core/                  IMqContext / AbstractMqContext（门面 + 处理线程）
            │                          IMqMessageReceiver / AbstractMqMessageReceiver（接收段）
            │                          IMqMessageProcessor / AbstractMqMessageProcessor（分发段）
            │                          IMqRecorder（三层记录真源）· IMqRecordSession（处理段记录会话）
            │                          IMqRecorderRegistry（记录器注册表）· IMqMessageMonopolizer（单飞）
            │                          IMqMessagePayloadConverter / MqPayloadConverterRegistry（负载转换）
            ├── producer/              IMqMessageProducer（厂商无关发送契约）
            ├── consume/               IMqConsumer（业务消费者）· IConsumerRegistry（路由表）
            ├── vo/                    MqMessageVO · MqMessageIncomeVO · MqConsumeVO · MqRecordVO · MqSendRecordVO
            ├── enums/                 MqMessageStatusEnum（主记录状态机）· MqMessageConsumeStatusEnum（台账成败）
            │                          · MqSendStatusEnum（发送记录状态）
            ├── exception/             MqConsumeException（retryFlag 重试声明）
            └── impl/                  InMemoryMqRecorder · InMemoryMqMessageMonopolizer
                                       · InMemoryConsumerRegistry（内存基本实现）
                                       core/impl/SimpleMqRecorderRegistry（记录器注册中心实现）
```
