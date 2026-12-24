# Redis 模块 - Redisson 分布式组件集

## 模块概述

Redis 模块（`com.tbs:redis`）是基于 **Redisson**（`redisson-spring-boot-starter`）的分布式组件实现集，为平台各 SPI 提供生产级 Redis 落地：

| 能力域 | 组件 | 对接的 SPI |
|--------|------|-----------|
| 客户端装配 | `BasicRedisConfig` / `TypedPayloadRedisSerializer` | Redisson（编解码与序列化统一） |
| Spring Cache | `RedissonCacheConfig`（管理器 + L2 提供者） | cache-api：`ILevelCacheProvider` |
| TTL 装饰 | `RedissonTtlCacheDecorator` / `RedissonAdaptTtlCache` | cache-api：`ITtlCacheDecorator` |
| 键值存储 | `RedisDataHolder` | common：`IDataHolder` / `IMatchKeyFounder` |
| 分布式锁 | `RedissonLockProvider` / `RedissonLock` | lock（async 模块）：`ILockProvider` |
| 事件广播 | `AbstractRedisEventSupport` / `SimpleRedisEventSupport` | broadcast（async 模块）：`IDistributedBusSupport` 等 |
| 任务持久化 | `RedisTaskStore` | schedule（async 模块）：`TaskStore` |
| MQ v2 协作 | `RedisMqRecorder` / `RedisMqMessageMonopolizer` | mq-api：`IMqRecorder` / `IMqMessageMonopolizer` |

> MQ 支撑说明：v1 时代的 `AbstractRedisIdempotentStore` / `RedisFaildMessageStore`（对接 mq-api `IIdempotentStore`/`IFailedMessageStore`）已随 **MQ v2 重构下线**；v2 的存储契约 `IMqRecorder`（主记录 + 消费台账、失败留痕）与协作契约 `IMqMessageMonopolizer`（跨实例消息单飞）已由 `com.tbs.redis.mq` 提供 Redis 落地（见第 9 节）。`IConsumerRegistry` 仍使用 mq-api 内存实现——它存的是本地 `IMqConsumer` 实例，无法跨实例序列化。

**单 Maven 模块**（artifactId `redis`，21 个源文件），依赖 `com.tbs:common`、`com.tbs:cache-api`、`com.tbs:mq-api`（MQ v2 协作契约）、`com.tbs:oss-api`、`redisson-spring-boot-starter`。

Redisson 客户端本身由 `redisson-spring-boot-starter` 基于 Spring Boot 标准 `spring.redis.*` 配置自动创建，本模块通过 `RedissonAutoConfigurationCustomizer` 定制编解码与线程参数。

## 模块结构

```
redis-mod/
└── src/main/java/
    ├── com.tbs.redis/                # 核心装配（@EnableTbsRedis 扫描范围）
    │   ├── annotation/               # @EnableTbsRedis
    │   ├── codec/                    # TypedPayloadRedisSerializer（Redisson Codec 实现）
    │   ├── config/                   # BasicRedisConfig / RedissonCacheConfig / RedisPackAutoRegister
    │   │   └── property/             # RedisProperty(tbs.redis) / RedissonCacheProperty(tbs.redission.cache)
    │   ├── constants/                # RedisBeanNameConstants（序列化器 Bean 名）
    │   └── holder/                   # RedisDataHolder
    ├── com.tbs.cache.redis/          # 缓存侧（经 tbs.cache.* 配置或宿主扫描生效）
    ├── com.tbs.lock.redis/           # 锁侧（经 tbs.lock.lock-provider-type 配置生效）
    ├── com.tbs.redis.mq/             # MQ v2 协作实现（RedisMqRecorder / RedisMqMessageMonopolizer，手动注册 Bean）
    ├── com.tbs.broadcast.redis/      # 广播侧（需注册为 Bean）
    └── com.tbs.schedule/             # 调度持久化（注册为 Bean 后供调度内核收集）
```

## 启用方式

模块无 `spring.factories`，通过注解 + 配置双重启用：

```java
@SpringBootApplication
@EnableTbsRedis   // @Import(RedisPackAutoRegister)：扫描 com.tbs.redis 包，注册 Feature.REDIS
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

```yaml
spring:
  redis:                    # Redisson 客户端连接参数（redisson-spring-boot-starter 消费）
    host: 127.0.0.1
    port: 6379
    password: 123456

tbs:
  redis:
    enable: true            # 必须为 true：控制序列化器 Bean 装配（见"使用注意事项"）
    value-serializer: com.tbs.redis.codec.TypedPayloadRedisSerializer  # 可选：自定义 Redisson Codec 实现类
```

> **启用即必须 `tbs.redis.enable=true`**：`BasicRedisConfig` 中的 Customizer 兜底按 Bean 名获取 `REDIS_VALUE_SERIALIZER` Codec，`enable=false` 时该 Bean 不存在，Redisson 初始化将抛出异常（详见"使用注意事项"）。

## 核心组件

### 1. BasicRedisConfig - 客户端与编解码装配

- **`RedissonAutoConfigurationCustomizer`** Bean：在 Redisson starter 创建客户端前定制 `Config`——
  - **Codec**：优先取容器中的 `Codec` Bean；否则按名称取 `REDIS_VALUE_SERIALIZER` 编解码器 Bean；
  - **线程**：`threads=8`、`nettyThreads=8`（硬编码）。
- **`REDIS_VALUE_SERIALIZER`** Bean（类型为 Redisson `Codec`，`@ConditionalOnMissingBean(name=...)` + `@ConditionalOnProperty(tbs.redis.enable=true)`）：
  - `tbs.redis.value-serializer` 配置了实现类 → 经无参构造反射实例化；
  - 未配置 → 使用 `TypedPayloadRedisSerializer`（`BaseCodec` 实现，内部类型化序列化 profile）：非 final 对象或强制白名单类型（默认 `Long`）自动套类型化信封还原运行时类型，String 等 raw final 类型保持普通 JSON 语义，旧普通 JSON 数据读取兼容（无法还原类型时回落 Map）。

**TypedPayloadRedisSerializer**：直接继承 Redisson `BaseCodec`（编码 `TypedPayloadUtils.serialize` → ByteBuf，解码反向），继承 `BaseCodec` 默认映射后 key 与 value 使用同一编解码器。注意：字符串 key 会被 JSON 序列化为带引号的 JSON 字符串，调度 TaskStore 等需纯文本 key 的组件因此改用 `StringCodec`，见下文。

### 2. 配置说明

#### tbs.redis（RedisProperty）

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `enable` | boolean | **false** | 序列化器 Bean 装配开关（启用模块必须为 true） |
| `value-serializer` | Class | null | 自定义 Redisson `Codec` 实现类（无参构造） |

#### tbs.redission.cache（RedissonCacheProperty）

| 属性 | 类型 | 默认值 | 说明 |
|------|------|--------|------|
| `cache-timeout` | long | 3600 | **单位：秒**，缓存默认 TTL（配置类内部 ×1000 转毫秒） |
| `allow-null-values` | boolean | false | 是否允许缓存 null |
| `transaction` | boolean | false | 是否开启事务感知（`setTransactionAware`） |
| `max-idle-time` | long | 1800 | key 最大空闲时间（秒），0 不限制 |
| `max-size` | int | 2048 | 缓存最大条目数，0 不限制 |
| `eviction-mode` | EvictionMode | LRU | 容量超限清除模式（LRU / LFU / NONE） |

> `cache-timeout` 单位为秒（默认 3600 = 1 小时），配置类中以 `cacheTimeout*1000` 传给 Redisson `CacheConfig`。

### 3. RedissonCacheConfig - Spring Cache 管理器

- **`redisCacheManager`**（`@ConditionalOnMissingBean(RedissonSpringCacheManager.class)`）：匿名子类覆盖 `createDefaultConfig()`——以 `cacheTimeout*1000`（TTL）、`maxIdleTime*1000`、`maxSize`、`evictionMode` 构建默认 `CacheConfig`；随后 `setCodec(redissonClient 配置的 codec)`、`setAllowNullValues`、`setTransactionAware(transaction)`；
- **`redissonLevelCacheProvider`**（`@ConditionalOnProperty(tbs.cache.multi-level.enabled=true)`）：多级缓存 L2 提供者，委托管理器按 cacheName 创建/复用缓存实例。

### 4. 缓存侧三件套（com.tbs.cache.redis）

| 组件 | 行为 |
|------|------|
| `RedissonTtlCacheDecorator`（`@Component`，order=1000） | `support()`：unwrap 得到 `RedissonCache`；`decorateCache()`：包装为 `RedissonAdaptTtlCache`（默认过期时长 = `cacheTimeout` 秒） |
| `RedissonAdaptTtlCache` | `expireAll`：`nativeCache.expire(Duration)`（expireTime 为 null 用默认时长）；`expire`：原生缓存为 `RMapCache` 时 `expireEntry(key, ttl, 0)`（已过期则直接 `remove`） |
| `RedissonLevelCacheProvider`（order=1000） | `getCache(name, ttl)` **不绑定业务 TTL**——记录 warn"please use @ExpireOn"后委托管理器按全局配置创建 |

### 5. RedisDataHolder - 键值存储

实现 `IDataHolder` + `IMatchKeyFounder`（非自动注册，经 `tbs.data.data-holder` 配置指定），基于 `RBucket`：

```java
redisDataHolder.set("user:" + id, user, true);          // force=true 强制写；false 仅键不存在时写（trySet）
Optional<User> user = redisDataHolder.get("user:" + id);
redisDataHolder.remove("user:" + id);
redisDataHolder.containsKey("user:" + id);

Collection<String> matched = redisDataHolder.find("user:*");        // getKeysByPattern 模式匹配
Collection<Map.Entry<String, Object>> entries =
    redisDataHolder.findEntries("session:*");                        // 匹配键并逐个取值

int size = redisDataHolder.size();                       // RKeys.count()
```

> **危险**：`clear()` 实现为 `RKeys.flushall()`——**清空整个 Redis 实例所有数据**，绝非仅本应用前缀。接入 `tbs.data` 前务必确认无共享实例混用。

### 6. 分布式锁（com.tbs.lock.redis）

经 `tbs.lock.lock-provider-type: com.tbs.lock.redis.RedissonLockProvider` 启用：

- **`RedissonLock`**：包装 `RLock`——`tryLock(Duration)`（毫秒等待，中断恢复标志后返回 false）、`unLock()`、`isLocked()`、`isHeldByCurrentThread()`；
- **`RedissonLockProvider`**：`getLocker(Object target)` → `RedissonLock(target.toString())`；`getConditionLocker(target)` → 匿名 `IConditionLock` + 内部类 `RedissonLockCondition`；
- **`RedissonLockCondition`**：基于 `RCountDownLatch`（conditionKey = `锁键:condition`）实现 `Condition`——`await` 系列先 `trySetCount(1)` 再等待；`signal()` → `countDown()`；**`signalAll()` 与 `signal()` 等价**（Redisson CountDownLatch 计数到 0 的特性限制）。

```java
ILock lock = lockProvider.getLocker("order_lock:" + orderId);
if (lock.tryLock(Duration.ofSeconds(10))) {
    try {
        // 业务处理
    } finally {
        if (lock.isHeldByCurrentThread()) {
            lock.unLock();
        }
    }
}
```

### 7. Redis 事件广播（com.tbs.broadcast.redis）

在启动类标注 `@EnableTbsRedisBroadcast` 即开箱装配 `SimpleRedisEventSupport`，将 async 进程内事件系统桥接到 Redis Pub/Sub（基于 `RTopic`）。与 RabbitMQ 广播可同时标注：Redis 支持以 `@Primary` 优先被事件总线选中；生产建议只启用一种广播能力。

- **`AbstractRedisEventSupport<T>`**（抽象基类，自定义时注册为 Bean）：
  - 抽象方法：`getChannel()`（频道名）、`getEventBus()`（事件总线）、bridge/unbridge（继承 `AbstractDistributedSupport` 的数据桥接约定）；
  - `@PostConstruct initMessageListenerContainer()`：`RTopic.addListener` 注册监听——收到消息后若容器内 `IEventBus` 已装配 `IDistributedBusSupport` 则走该支持分发，否则 `unbridge` 后直接 `getEventBus().inqueueEvent()` 入队；
  - `broadcastEvent(result)`：`topic.publish(result)` 发布到频道。
- **`SimpleRedisEventSupport`**（默认桥接实现）：频道固定 **`tbs.event.channel`**；`nodeId()` 返回频道名；`handleEvent` 经 `IEventDispatcher` 分发到本地订阅者；桥接 `IPublishResult` ↔ `SimpleDistributedAcceptedPublishResult`（内部 `SimpleDataBridge`：bridge 取 `event`/`publisherId`/`handleMode`，unbridge 还原为 `SimplePublishResult`，发布者身份以仅携带标识的 `SimplePublisherRef` 承载，接收方不需要同名发布者 Bean）。
- **事件序列化**：广播载荷多态字段 `IEvent` 经 common 类型化载荷信封（`@TypedPayload`）序列化，事件实现类需提供无参构造且字段可 JSON 反序列化；Redis 值默认经 `TypedPayloadRedisSerializer`（String 等 raw final 值保持普通 JSON，非 final/强制白名单对象套信封），完整规则见 [类型化载荷序列化能力说明](../docs/typed-payload-serialization-guide.md)。

```java
@EnableTbsRedisBroadcast
@SpringBootApplication
public class AppApplication {
}

// 自定义频道/载荷时继承 AbstractRedisEventSupport<T> 并注册为 Bean
```

### 8. 调度任务持久化（RedisTaskStore）

`TaskStore` SPI 的 Redis 实现（注册为 Bean 后被 async 调度内核自动收集，实现重启恢复）：

- 存储：Redis Hash **`schedule:task`**（key/value 均为 `StringCodec` 编码，内容为 `TaskSubmissionTransformer` 序列化的 JSON 快照）；
- `save`：`isPersistable()==false` 的内存态任务跳过落盘（warn）；
- `loadUnfinished`：进程重启后逐条还原，单条损坏数据记 error（截断 128 字符摘要）并跳过，不阻断整体恢复。

> 原第 9 节「MQ 幂等与失败消息存储」已随 MQ v2 重构删除（`com.tbs.mq` 包与两个存储类不再存在）。

### 9. MQ v2 协作实现（com.tbs.redis.mq）

mq-api v2 记录驱动模型的两个协作契约的 Redis 落地，均**不加 `@Component`**（装配权留给使用方，与内存实现二选一，避免重复注册）：

| 实现 | 契约 | 存储/机制 |
|------|------|-----------|
| `RedisMqRecorder<R,T>` | `IMqRecorder` | 主记录 Hash `mq:recorder:{recorderId}:{contextId}:main`、失败留痕 Hash `...:error`、消费台账 List `...:ledger`、完成归档 Hash `...:done:{yyyyMMddHH}`、发送记录单键 `mq:recorder:{recorderId}:send:{messageId}`（更新锁 `...:send-lock:{messageId}`）；`record` 以 `HSETNX` 幂等建档；PROCESSED 时记录迁入完成层并随桶 3 天过期，其余消费层不设 TTL，发送记录按状态设 TTL（SEND_FAILED 7 天、SENT 3 天，`updateSend` 在分布式锁内记录最新结果、不存在则新建）；发送记录当前仅留痕，无补发与扫描枚举能力 |
| `RedisMqMessageMonopolizer` | `IMqMessageMonopolizer` | 经 `ILockProvider` 取锁，键 `mq:monopoly:{contextId}:{messageId}`，`tryLock(Duration.ZERO)` 不等待抢占；锁实现由宿主 `tbs.lock.lock-provider-type` 决定（本模块配套 `RedissonLockProvider`） |

> 记录器 Bean 的记录器ID默认为 `RedisMqRecorder.RECORDER_ID`（10002）；消费上下文通过 `getRecorderId()` 声明所需记录器ID，由 `mq-api` 的 `IMqRecorderRegistry`（`SimpleMqRecorderRegistry`）按ID解析，未注册即启动失败（不再静默回落内存记录器）。发送记录装饰器 `RecordingMqMessageProducer` 需要容器内唯一的 `IMqRecorder` Bean。

```java
@Bean
public IMqRecorder<Message, MyEvent> myRecorder() {
    return new RedisMqRecorder<>();
}

@Bean
public IMqMessageMonopolizer myMonopolizer() {
    return new RedisMqMessageMonopolizer();
}
```

实现要点：

- **序列化偏离模块常规 JSON**：键用 `StringCodec`（冒号分层可巡检），值用 `SerializationCodec`（JDK 序列化）。原因是契约层 VO 已强制 `Serializable`，且台账行携带 `Exception` 对象——JSON 无法无损往返异常实例。
- **厂商原始消息不落库**：建档前剥离 `rawMessage`（如 Spring AMQP `Message` 不保证可序列化且体积大），`get` 回查得到的是 `payload`/`headers`/`flag` 可用的副本，重试回灌据此还原。
- **过期策略**：会话内 `updateFlag(PROCESSED)` 提交时先把记录写入按小时分桶的完成层（`...:done:{yyyyMMddHH}`）并设 3 天 TTL，再从主记录层删除；主记录层因此只留 RECEIVED/FAILED（处理中语义由单飞锁表达，不落中间态），失败留痕 `...:error` 与台账 `...:ledger` 永不主动过期。`get` 只读主记录层，不回查完成层。
- **单飞按线程持有**：锁可重入，`monopolize`/`release` 必须同线程配对（`AbstractMqContext` 处理循环已保证）；抢占器不做 Redisson 直连，统一走 `ILockProvider`，锁生命周期由 provider 决定（Redisson 看门狗续期、进程崩溃自动释放）。
- **记录会话按序提交**：`openSession` 返回的 `IMqRecordSession` 在会话内暂存写入，`commit` 时按登记顺序逐条落库；Redis 无跨键事务，commit 中途失败时已执行部分无法回滚，会话立即关闭并抛异常，恢复依赖主记录滞留 `RECEIVED`（未落终态）扫描 + 整体重放（消费者必须幂等）；`rollback` 丢弃未提交写入并关闭会话。

## 装配途径说明

模块组件的生效途径分三类，接入前请确认对应途径已就位：

| 途径 | 组件 | 说明 |
|------|------|------|
| `@EnableTbsRedis` 自动扫描 | `BasicRedisConfig`、`RedissonCacheConfig`、codec、常量 | 扫描范围仅 `com.tbs.redis` 包，注册 `Feature.REDIS` |
| 宿主组件扫描（`@ComponentScan` 覆盖 `com.tbs`） | `RedissonTtlCacheDecorator`（`@Component`） | 宿主仅扫描自身包时不会生效 |
| 配置指定类名 / 手动注册 Bean | `RedisDataHolder`（`tbs.data.data-holder`）、`RedissonLockProvider`（`tbs.lock.lock-provider-type`）、`RedisTaskStore`、广播支持、`RedisMqRecorder` / `RedisMqMessageMonopolizer` | 按需接入 |

## 使用注意事项

1. **`clear()` = `flushall()`**：`RedisDataHolder.clear()` 清空整个 Redis 实例，共享实例环境严禁调用
2. **必须 `tbs.redis.enable=true`**：Customizer 未找到其他 `Codec` Bean 时按名称获取 `REDIS_VALUE_SERIALIZER`——`enable=false` 时 Bean 不存在，`getBean` 抛异常导致 Redisson 初始化失败（当前实现行为，启用模块即意味着置 true）
3. **key JSON 包装**：默认 `TypedPayloadRedisSerializer` 编解码的 String key 为 JSON 字符串，与本模块 StringCodec 纯文本 key 组件（如 `RedisTaskStore`）共存时注意键空间隔离；StringCodec 方案即为此设计
4. **编解码器跨服务一致**：读写两端（多个微服务）应配置相同 `value-serializer`，否则反序列化失败
5. **广播无确认/TTL**：Redis Pub/Sub 为即发即失，节点离线期间的广播事件不会补投；可靠事件请使用 rabbitmq-mod 的 MQ 广播
6. **条件锁 signalAll 语义弱化**：基于 CountDownLatch，`signalAll()` 等价 `signal()`，仅唤醒一次等待；多等待者场景需自行循环 signal
7. **锁键即 `target.toString()`**：`getLocker(Object)` 直接调用 toString 作为 Redis 锁键，自定义对象请实现有区分度的 toString（或直接传 String）
8. **MQ 记录过期口径**：仅已处理（PROCESSED）的主记录随完成层小时桶 3 天后自动过期；主记录层的未完成/失败记录、失败留痕 `...:error`、台账 `...:ledger` 不设 TTL——它们是重试扫描与人工补消费的唯一依据，切勿在 Redis 侧随意按前缀清理 `mq:recorder:*`，台账容量需由归档/清理任务另行治理

## 许可证

本项目采用 Apache License 2.0 许可证，详情请参阅 [LICENSE](../LICENSE) 文件。
