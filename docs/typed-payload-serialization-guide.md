# 类型化载荷序列化能力说明

本文说明项目内部序列化统一能力的协议、分层、自动信封规则、接入方式、兼容兜底与扩展方法。

## 1. 背景与目标

项目的内部序列化场景包括 MQ 负载、事件数据、Redis 值、`CacheUtils` 缓存值等。传统“无类型信息 JSON”遇到以下情况会失真：

- 接口/抽象类型字段（如 `IEvent`）反序列化时无法确定实现类；
- 泛型擦除的集合/Map/Cache（如 `List<Long>`、`List<Entity>`）读取时元素退化为 `String` 或 `LinkedHashMap`；
- 全局 Jackson 对某些类型做了定制（当前仅 `Long/long → String`，防止前端 ID 精度丢失），在无目标类型读取（如 Redis 值、Spring Cache `Object`）时字符串无法还原为 `Long`。

因此引入统一的「类型化载荷信封」协议：在需要多态/类型保真的序列化边界，用 `{type, payload}` 显式携带实现类信息，并支持旧普通 JSON 兼容读取与 Map 兜底。

### 设计边界

| 范围 | 是否启用自动信封 | 说明 |
| --- | --- | --- |
| 内部序列化 profile | 是 | `jsonTransformer`（MQ 负载/事件数据）、`TypedPayloadRedisSerializer`（Redis 值）、`CacheUtils.cacheableSet/get` |
| HTTP/前端契约 | 否 | Spring Boot 统一 `jacksonObjectMapper` 不挂载自动信封模块；`AjaxResult` 额外标注 `@NoTypedPayload`；仅显式 `@TypedPayload` 字段生效 |
| 普通 `JsonUtils` | 否 | 保持原 JSON 契约，不自动携带类型信息 |
| 纯内存对象/本地缓存 | 否 | 方法内对象、`CacheUtils.put/get` 的 `MapCacheHandler`、多级缓存 L1 Caffeine 直接存原始对象，不经过序列化 |
| 排除类型 | 否 | `@NoTypedPayload`、`tbs.typed-payload.excluded-types`、`excluded-packages` |

核心原则：

- 不启用 Jackson 全局 default typing，不使用 `@JsonTypeInfo` 类级多态；
- 协议核心不依赖任何 JSON 库，具体序列化通过 `ITypedPayloadFormat` SPI 适配；
- 写侧携带类型、读侧严格校验 + 兼容旧格式 + 宽松 Map 兜底；
- 不改变 HTTP/前端接口契约与 `AjaxResult` 等返回结构。

## 2. 总体架构

```text
common
└── com.tbs.common.data.envelope                   协议核心（零 Jackson/JsonUtils 依赖）
    ├── TypedPayloadEnvelope                       {type, payload} 线格式模型
    ├── IPayloadTypeResolver / SimplePayloadTypeResolver
    ├── ITypedPayloadPolicy / SimpleTypedPayloadPolicy
    ├── NoTypedPayload                             禁止自动信封注解
    ├── ITypedPayloadFormat                        序列化适配 SPI
    ├── TypedPayloadUtils                          统一编解码静态入口 + 兜底
    └── TypedPayloadTransformer                    内部 ITransformer 实现
└── com.tbs.common.data.envelope.jackson           Jackson 适配层
    ├── TypedPayload                               字段显式信封注解
    ├── TypedPayloadSerializer / TypedPayloadDeserializer
    ├── EnvelopePayloadSerializer                  信封 payload 字段专用序列化器
    ├── TypedPayloadAutoModule                     非 final 属性自动信封 Jackson 模块
    ├── TypedPayloadJacksonSupport                 节点规范化/解码/Map 兜底
    └── JacksonTypedPayloadFormat                  ITypedPayloadFormat 的 Jackson 实现
```

其他模块接入：

| 入口 | 实现 | 说明 |
| --- | --- | --- |
| `jsonTransformer` Bean | `CommonTransformerConfig` 注册 `TypedPayloadTransformer` | `JsonTransformer` 保留纯 JSON 转换；业务可提供同名 Bean 覆盖 |
| Redis 值编解码器 `REDIS_VALUE_SERIALIZER` | `BasicRedisConfig` 默认 `TypedPayloadRedisSerializer`（Redisson `Codec`） | 可通过 `tbs.redis.value-serializer` 指定 Redisson `Codec` 实现类覆盖 |
| `CacheUtils` | `cacheableSet` 用 `TypedPayloadUtils.toJSONString`；`cacheableGet` 用 `parseListOrMap` | 取代原 `CACHE_UTILS_SET` 受限 default typing |
| MQ 默认 JSON 转换器 | `JsonMqPayloadConverter` 委托 `ITransformer` | 广播负载等非 final 对象走信封 |
| 事件数据 | `SimpleEvent` 经 `jsonTransformer` | 事件根/多态字段走信封 |
| HTTP 契约 | Boot 统一 `jacksonObjectMapper` | 不挂载自动模块；`AjaxResult` 标注 `@NoTypedPayload` |

### 内部分层与隔离

`JacksonTypedPayloadFormat` 创建独立的内部 `ObjectMapper`：

1. 以容器统一 `jacksonObjectMapper` 的 `copy()` 为基线（保留日期、Long→String 等既有配置）；
2. 注册 `TypedPayloadAutoModule`；
3. 不修改 Boot 统一 mapper，因此 Spring MVC/HTTP 契约 mapper 与内部 profile 相互隔离。

## 3. 线格式

基本线格式：

```json
{
  "type": "com.tbs.app.service.impl.push.PushMessageEvent",
  "payload": {
    "eventId": "push-message-1",
    "eventName": "push-message-event",
    "eventPriority": 0
  }
}
```

字段固定为两个键：

| 键 | 类型 | 说明 |
| --- | --- | --- |
| `type` | String | 实现类全限定名（FQCN），由 `IPayloadTypeResolver` 解析 |
| `payload` | Object | 载荷内容，嵌套 JSON 对象/数组/标量，不做二次字符串转义 |

集合根对象示例（含强制信封的 `Long` 元素）：

```json
{
  "type": "java.util.ArrayList",
  "payload": [
    { "type": "java.lang.Long", "payload": "1234567890123456789" },
    { "type": "java.lang.Long", "payload": "1234567890123456790" }
  ]
}
```

Map 根对象示例（String 值保持 raw，非 final 值套信封）：

```json
{
  "type": "java.util.HashMap",
  "payload": {
    "name": "raw-string",
    "entity": {
      "type": "com.tbs.demo.DemoEntity",
      "payload": { "id": "1001", "name": "demo" }
    }
  }
}
```

## 4. 自动信封规则

策略统一由 `ITypedPayloadPolicy` 判定，默认实现为 `SimpleTypedPayloadPolicy`。

### 4.1 根对象（`TypedPayloadTransformer`）

- `policy.shouldEnvelope(runtimeClass)` 为 `true`：写为完整根信封；
- 或 `policy.isForcedType(runtimeClass)` 为 `true`（默认 `java.lang.Long` / `long`）：写为完整根信封；
- 否则按普通 JSON 写出（如 `String`、`Integer`、`Boolean`、未加入白名单的 final 类型）。

> 这样既不把 String 等基础 raw 值统一包装，又能保证 `Long` 在 Redis 值 / Spring Cache `Object` 这类无目标类型读取场景不因 `Long → String` 定制丢失类型。

### 4.2 POJO 属性（`TypedPayloadAutoModule`）

内部 profile 反序列化/序列化 Bean 时：

- 跳过整个被排除的 Bean 类型（`policy.isExcludedType(beanClass)`）；
- 跳过已有 serializer 的属性（`writer.hasSerializer()`），保护显式 `@TypedPayload` 或业务自定义 Jackson 序列化器，避免重复赋值冲突；
- 属性上或成员上标注 `@NoTypedPayload` 时跳过；
- 属性**声明类型**满足 `policy.shouldEnvelope(rawClass)`（即非 final 类型且未被排除）时，自动使用 `TypedPayloadSerializer`；
- 声明类型为 final 的普通属性（如 `Long id`）不自动套信封：字段声明类型明确，序列化后的字符串可由该字段的 `Long` 反序列化器（`ToStringOrNumberDeserializer`）还原；
- 显式 `@TypedPayload` 始终生效（即使字段声明类型为 final）。

### 4.3 集合/Map 元素（`normalizePayload` / `wrapIfNeeded`）

集合与 Map 的元素位于泛型擦除后的匿名位置，序列化信封 payload 时：

- 非 final 元素或强制白名单元素包装为元素级 `TypedPayloadEnvelope`；
- `String` 保持 raw；数组保持 raw；排除类型保持 raw；
- 嵌套集合/Map 递归处理；Map 的 key 保持不变（JSON 对象键）。

> 这是 `List<Long>` 能还原为 `List<Long>` 的关键：仅根 `ArrayList` 套信封不够，元素 `Long` 必须按强制白名单套元素信封。

### 4.4 排除与强制白名单

| 机制 | 作用范围 | 说明 |
| --- | --- | --- |
| `@NoTypedPayload` | 类型/字段/方法/参数 | 标注类型时跳过该类型自身属性的自动信封；标注字段时跳过该字段；优先于策略 |
| `tbs.typed-payload.excluded-types` | 类型全限定名 | 排除自动信封 |
| `tbs.typed-payload.excluded-packages` | 包名 | 排除自动信封 |
| `tbs.typed-payload.forced-types` | 基础类型全限定名 | 追加到内置强制白名单；默认内置 `java.lang.Long` / `long` |
| 自定义 `ITypedPayloadPolicy` Bean | 全局 | 注册后覆盖默认策略（`@ConditionalOnMissingBean`） |

排除规则对强制白名单同样生效：被排除类型即使在 `forcedTypes` 中也不会自动套信封。

## 5. 统一 API 说明

### 5.1 `TypedPayloadUtils`

包：`com.tbs.common.data.envelope`，静态工具类。

#### 编码

| 方法 | 说明 |
| --- | --- |
| `TypedPayloadEnvelope encode(Object payload)` | 载荷包装为信封（`type = payload.getClass().getName()`）；`payload == null` 返回 `null` |
| `byte[] toJSONBytes(Object payload)` | 载荷编码为类型化 JSON 字节；`payload == null` 返回 `null` |
| `String toJSONString(Object payload)` | 载荷编码为类型化 JSON 字符串；`payload == null` 返回 `null` |

#### 统一序列化/反序列化（第三方推荐入口）

第三方模块无需了解 `ITransformer`、`ITypedPayloadFormat` 或 Jackson 细节，直接调用以下方法即可与内部 MQ/Redis/事件链路保持完全一致的策略：

| 方法 | 说明 |
| --- | --- |
| `byte[] serialize(Object value)` | 内部 profile 序列化：`shouldEnvelope || isForcedType` 套信封，String 等 raw 值按普通 JSON 输出 |
| `String serializeToString(Object value)` | 同上，返回 UTF-8 JSON 字符串 |
| `Object deserialize(byte[] bytes)` | 以 `Object` 为目标还原：信封还原原对象，旧普通 JSON 还原为自然 Map/List/标量 |
| `<T> T deserialize(byte[] bytes, Class<T> expectedType)` | 按目标类型还原：信封严格校验还原，失败且目标可承载 Map 时回退 Map；非信封按旧普通 JSON 绑定；最终无法还原返回 `null` |
| `Object deserialize(String json)` / `<T> T deserialize(String json, Class<T> expectedType)` | 字符串形态重载 |
| `<T> T deserializeOrMap(byte[] bytes, Class<T> expectedType, Map<String, Object> dataMap)` | 宽松模式，等价于 `parseObjectOrMap`，失败时写入 `dataMap`、主返回 `null` |
| `<T> T deserializeOrMap(String json, Class<T> expectedType, Map<String, Object> dataMap)` | 字符串形态重载 |

`TypedPayloadTransformer.transform/reverseTransform` 直接委托 `serialize/deserialize`，因此内部 `jsonTransformer`、MQ 负载、Redis 值与本工具输出格式完全一致。注意：该入口属于内部类型化序列化 profile；HTTP/前端契约仍使用 `JsonUtils` 与 Boot 统一 mapper，不自动套信封。

#### 严格解码（失败断言抛出）

| 方法 | 说明 |
| --- | --- |
| `<T> T parseObject(TypedPayloadEnvelope envelope, Class<T> expectedType)` | 校验信封/期望类型/type/payload，解析实现类并校验具体类且可赋值给 `expectedType`，还原对象 |
| `<T> T parseObject(byte[] bytes, Class<T> expectedType)` | 信封优先；非信封按旧普通 JSON 绑定目标类型；仍失败且目标可承载 Map 时返回 Map，否则断言抛出 |
| `<T> T parseObject(String json, Class<T> expectedType)` | 同上，字符串入参 |

严格模式校验规则（全部使用 `AssertUtil` + `CommonI18nConstant.TYPED_PAYLOAD_*`）：

1. 信封不能为空；
2. `expectedType` 不能为空；
3. `type` 不能为空；
4. `type` 解析到的类不能为空、必须是具体类（非接口/抽象/基本类型/数组），且必须可赋值给 `expectedType`；
5. `payload` 不能为空；
6. 载荷绑定失败或集合/Map 递归解析失败按系统错误断言抛出。

#### 宽松读取（推荐，降级数据写入入参 Map/List，主返回 `null`）

| 方法 | 说明 |
| --- | --- |
| `<T> T parseObjectOrMap(byte[] bytes, Map<String, Object> dataMap)` | 不传目标类型，直接降级写入 `dataMap` |
| `<T> T parseObjectOrMap(String json, Map<String, Object> dataMap)` | 字符串重载 |
| `<T> T parseObjectOrMap(byte[] bytes, Class<T> expectedType, Map<String, Object> dataMap)` | 带目标类型校验 |
| `<T> T parseObjectOrMap(String json, Class<T> expectedType, Map<String, Object> dataMap)` | 字符串重载 |
| `<T> List<T> parseListOrMap(byte[] bytes, List<Map<String, Object>> dataList)` | 集合信封宽松读取 |
| `<T> List<T> parseListOrMap(String json, List<Map<String, Object>> dataList)` | 集合信封宽松读取，字符串重载 |

`parseObjectOrMap` 规则：

| 输入情况 | 主返回 | 入参 `dataMap` |
| --- | --- | --- |
| `bytes/json` 为空 | `null` | 不改动 |
| 信封且目标可用、类型合法、绑定成功 | 目标对象 | 不改动 |
| 未传 `expectedType`（`null`） | `null` | 将解包后的 payload Map `putAll` 写入 |
| `type` 缺失/解析不到/非具体类/非期望类型子类 | `null` | 将解包后的 payload Map `putAll` 写入 |
| 绑定失败 | `null` | 能解包为 Map 时写入 |
| 旧普通 JSON 且传了 `expectedType`，按目标绑定成功 | 目标对象 | 不改动 |
| 旧普通 JSON 绑定目标失败/未传目标类型 | `null` | 解析为 Map 并解包后 `putAll` 写入 |
| 完全无法解析为 JSON 对象 | `null` | 不改动 |
| `dataMap == null` | `null` | 不抛出 |

补充约束：

- 写入使用 `putAll`，**不主动 `clear()`** 调用方传入的 `dataMap`，保留已有内容；
- 嵌套信封会被递归剥除外壳后写入（`unwrapGeneric`），业务使用 Map 时不出现嵌套 `{type,payload}` 包装；
- payload 为数组或标量时不会写入 `dataMap`（按无法转 Map 处理）；
- 宽松模式不触发业务断言异常，仅记录 debug/warn 日志。

`parseListOrMap` 规则：

- 仅处理“根信封类型为 Collection 实现、payload 为数组”的集合信封；
- 逐元素解析：元素为信封时尝试按信封还原（`Object` 目标），失败则解包为 Map 兜底并加入 `dataList`，同时该兜底值仍作为元素保留在返回列表中；元素为 raw 值则解包后返回，若为 Map 也加入 `dataList`；
- 旧普通 JSON（非信封）返回 `null`（`CacheUtils` 将其视为缓存未命中回源）；
- 根不是集合信封时返回 `null`，若解包结果是 Map 则追加到 `dataList`。

#### 策略获取

| 方法 | 说明 |
| --- | --- |
| `ITypedPayloadPolicy getPolicy()` | 返回当前生效策略；优先容器 Bean，取不到使用默认策略（含 Long 强制白名单） |

### 5.2 `TypedPayloadTransformer`

实现 `com.tbs.common.data.ITransformer<Object>`，注册为默认 `jsonTransformer` Bean。

| 方法 | 行为 |
| --- | --- |
| `byte[] transform(Object value)` | `value == null` 返回 `null`；`shouldEnvelope || isForcedType` 时写信封，否则写普通 JSON |
| `<T> T reverseTransform(byte[] value, Class<T> clazz)` | 信封优先按 `clazz` 严格解码；失败时若 `clazz` 可承载 `LinkedHashMap` 则尝试 Map 兜底/转换；非信封走旧普通 JSON 解析，最后 Map 兜底；无法还原返回 `null` |

## 6. SPI 与扩展点

### 6.1 `ITypedPayloadFormat`（序列化适配 SPI）

包：`com.tbs.common.data.envelope`。

| 方法 | 说明 |
| --- | --- |
| `byte[] serializeEnvelope(TypedPayloadEnvelope envelope)` | 信封 → 字节，失败返回 `null` |
| `String serializeEnvelopeToString(TypedPayloadEnvelope envelope)` | 信封 → 字符串，失败返回 `null` |
| `byte[] serializePlain(Object value)` | 普通对象 → 字节（不套外层信封），失败返回 `null` |
| `TypedPayloadEnvelope decodeEnvelope(byte[] data)` | 提取信封，非信封/失败返回 `null` |
| `TypedPayloadEnvelope decodeEnvelope(String data)` | 同上，字符串 |
| `<T> T convertPayload(Object payload, Class<T> targetClass)` | 载荷内容绑定到目标类 |
| `<T> T parsePlain(byte[] data, Class<T> targetClass)` | 旧普通 JSON 直接绑定，失败返回 `null` |
| `<T> T parsePlain(String data, Class<T> targetClass)` | 同上，字符串 |
| `Map<String, Object> parsePlainMap(byte[] data)` | 旧普通 JSON 转 Map，失败返回 `null` |
| `Map<String, Object> parsePlainMap(String data)` | 同上，字符串 |

实现解析顺序（`TypedPayloadUtils.requireFormat`）：

1. 容器中 `ITypedPayloadFormat` Bean（优先级最高，可自定义替换）；
2. `ServiceLoader` 发现（common 资源 `META-INF/services/com.tbs.common.data.envelope.ITypedPayloadFormat` 默认指向 `JacksonTypedPayloadFormat`）；
3. 都没有时按系统错误断言抛出 `common.typed-payload.format.missing`。

更换主序列化能力时：实现新的 `ITypedPayloadFormat` 适配并注册为 Bean 或替换 ServiceLoader 文件即可，协议核心、`TypedPayloadTransformer`、`CacheUtils` 无需改动。字段自动信封的 Jackson 适配则需要对应新增注解/模块或显式调用 `TypedPayloadUtils`。

### 6.2 `IPayloadTypeResolver`

包：`com.tbs.common.data.envelope`，方法 `Class<?> resolve(String typeName)`。

- 默认 `SimplePayloadTypeResolver`：按 FQCN 使用 `Class.forName` 解析，失败返回 `null`；
- 容器中存在自定义 `IPayloadTypeResolver` Bean 时优先使用；
- 严格/宽松解码最终都会校验实现类具体性及与期望类型的可赋值性。

安全提示：默认实现会按 JSON 中的 `type` 加载类，适用于可信内部链路；若存在不可信输入场景，应注册白名单/注册表实现的 `IPayloadTypeResolver`。

### 6.3 `ITypedPayloadPolicy`

方法：

| 方法 | 说明 |
| --- | --- |
| `boolean shouldEnvelope(Class<?> type)` | 是否自动套信封 |
| `boolean isExcludedType(Class<?> type)` | 是否排除 |
| `boolean isForcedType(Class<?> type)` | 是否强制信封白名单（默认方法返回 `false`） |

默认实现 `SimpleTypedPayloadPolicy`：

- `shouldEnvelope`：非 `null`、未排除、非基本类型/数组/枚举/注解、非 final → `true`；
- `isExcludedType`：命中 `@NoTypedPayload`、内置协议包（`TypedPayloadEnvelope.class` 及其包）、配置排除类型/包 → `true`；
- `isForcedType`：未排除且类型名为内置 `java.lang.Long`/`long` 或配置 `forced-types` → `true`；
- 提供无参、两参（排除）、三参（排除 + 强制）构造。

覆盖方式：注册自定义 `ITypedPayloadPolicy` Bean（`TypedPayloadConfig` 中方法带 `@ConditionalOnMissingBean`）。

### 6.4 字段注解 `@TypedPayload`

位置：`com.tbs.common.data.envelope.jackson.TypedPayload`（注意已从协议核心包迁至 Jackson 适配包）。

- 目标：`FIELD`、`METHOD`、`PARAMETER`；
- 组合 `@JacksonAnnotationsInside` + `@JsonSerialize(using=TypedPayloadSerializer.class)` + `@JsonDeserialize(using=TypedPayloadDeserializer.class)`；
- 仅作用于被标注字段，用于显式多态字段或 HTTP 契约中需要局部信封的字段；
- 反序列化器实现 `ContextualDeserializer`，使用字段完整 `JavaType`（含泛型内容类型）进行解码；
- 不要标注在接口类型自身上，避免序列化递归。

## 7. Jackson 适配层解码细节

`TypedPayloadJacksonSupport.decode(JsonNode, JavaType, ObjectMapper)`：

1. 节点为空/JSON `null` 返回 `null`；
2. 信封节点判定：JSON 对象、恰有两个字段、`type` 为字符串、包含 `payload`；
3. 信封节点：
   - 解析 `type` 得到实现类，校验具体类且 `expectedRaw.isAssignableFrom(implClass)`；
   - 按实现类分流解码：Collection（按期望 `JavaType` 内容类型递归解码元素）、Map（按 key/value 类型解码，元素支持信封递归）、数组、POJO（`treeToValue(payloadNode, implClass)`）；
   - 失败进入兜底链；
4. 非信封（旧普通 JSON）：按期望 `JavaType` 直接 `treeToValue`，失败进入兜底链；
5. 兜底链：`toFallbackValue` 递归剥除嵌套信封并转纯 Map/List/标量 →
   - 期望原始类型可接收该兜底值（如 `Object`/`Map`）直接返回；
   - 否则尝试 `convertValue(fallback, expectedType)`；
   - 期望类型为 `Object` 时返回兜底值；
   - 仍失败则记录 warn 并返回 `null`（不整体崩溃）。

集合元素解码：元素是信封时递归按声明元素类型解码；元素是旧普通 JSON 时按声明元素类型 `treeToValue`，失败返回剥壳后的 Map 兜底值。

编码侧 `normalizePayload` / `wrapIfNeeded`：对集合/Map 元素按策略套元素信封；POJO 字段由 `TypedPayloadAutoModule` 在 BeanSerializer 属性层面套信封；`TypedPayloadEnvelope.payload` 字段由 `EnvelopePayloadSerializer` 特殊处理，避免信封自身递归包装。

## 8. 配置说明

`TypedPayloadProperty` 前缀 `tbs.typed-payload`：

```yaml
tbs:
  typed-payload:
    excluded-types: []      # 排除自动套信封的类型全限定名
    excluded-packages: []   # 排除自动套信封的包名（含子包）
    forced-types: []        # 额外强制套信封的基础类型；内置已含 java.lang.Long/long
```

其他相关配置：

| 配置 | 默认 | 说明 |
| --- | --- | --- |
| `tbs.redis.value-serializer` | `TypedPayloadRedisSerializer`（未配置时使用） | Redisson `Codec` 实现类，配置后反射实例化覆盖默认 Bean |
| `jsonTransformer` Bean | `TypedPayloadTransformer` | 可通过同名 Bean 覆盖 `ITransformer<Object>` |
| `ITypedPayloadFormat` Bean | 无（ServiceLoader 默认 Jackson 实现） | 可注册自定义 Bean 优先替换 |
| `IPayloadTypeResolver` Bean | 无（默认 FQCN 解析） | 可注册白名单/注册表实现 |
| `ITypedPayloadPolicy` Bean | `SimpleTypedPayloadPolicy` | 可注册自定义策略覆盖 |

## 9. 错误处理与 i18n

common 新增常量（`CommonI18nConstant`）及资源 `messages-common.properties` / `messages-common_en_US.properties`：

| key | 中文文案 | 触发场景 |
| --- | --- | --- |
| `common.typed-payload.required` | 类型化载荷不能为空 | `parseObject(envelope,...)` 信封为 `null` |
| `common.typed-payload.expected-type.required` | 目标类型不能为空 | 严格解析未传 `expectedType` |
| `common.typed-payload.type.required` | 类型化载荷类型不能为空 | 信封 `type` 为空 |
| `common.typed-payload.type.invalid` | 类型化载荷类型无效：{0} | 类型无法解析/非具体类/不可赋值给目标类型 |
| `common.typed-payload.payload.required` | 类型化载荷内容不能为空 | 信封 `payload` 为空 |
| `common.typed-payload.parse.failed` | 类型化载荷解析失败 | 严格解析失败/空输入/绑定异常 |
| `common.typed-payload.format.missing` | 未找到类型化载荷序列化实现 | 无可用 `ITypedPayloadFormat` |
| `common.typed-payload.serialize.failed` | 类型化载荷序列化失败 | `CacheUtils.cacheableSet` 编码返回 `null` |

严格模式通过 `AssertUtil...i18n(...).throwIt()` 抛出；宽松模式/字段解码兜底仅记录 debug/warn，不抛业务断言。

## 10. 接入与使用示例

### 10.1 广播事件字段显式信封

`SimpleDistributedAcceptedPublishResult`：

```java
@TypedPayload
private IEvent event;
```

MQ 默认 `payloadFormat=json`，广播 JSON 中 `event` 字段写成：

```json
{
  "type": "com.tbs.broadcast.event.impl.SimpleEvent",
  "payload": {
    "eventId": "cache-op-...",
    "eventName": "cache-operate-event",
    "eventPriority": 0,
    "eventDataClass": "com.tbs.cache.invalidation.CacheOperateEvent",
    "eventData": "base64..."
  }
}
```

事件实现要求：提供无参构造、字段可被适配层反序列化（`SimpleEvent` 通过 `@JsonAutoDetect` 控制仅读写标准字段；`PushSentEvent`、`PushMessageEvent` 已提供无参构造）。

### 10.2 宽松读取（消费侧推荐）

```java
Map<String, Object> dataMap = new HashMap<>();
IEvent event = TypedPayloadUtils.parseObjectOrMap(bytes, IEvent.class, dataMap);
if (event == null && !dataMap.isEmpty()) {
    // 类型不可用/绑定失败，按普通 Map 数据继续处理
}
```

未传目标类型时直接承接 Map：

```java
Map<String, Object> data = new LinkedHashMap<>();
Object value = TypedPayloadUtils.parseObjectOrMap(bytes, data);
```

### 10.3 集合宽松读取（`CacheUtils` 内部）

```java
List<Map<String, Object>> fallback = new ArrayList<>();
List<Object> decoded = TypedPayloadUtils.parseListOrMap(json, fallback);
```

`CacheUtils.cacheableGet` 传入 `dataList=null`，旧 `@class` 或非集合信封返回 `null` 作为缓存未命中，由调用方回源重建。

### 10.4 `CacheUtils`

- `cacheableSet(key, value)`：将值包装成单元素 `ArrayList` 后经 `TypedPayloadUtils.toJSONString` 写入 `CACHE_UTILS_SET`；编码失败断言 `serialize.failed`；
- `cacheableGet(key)`：读取字符串后 `parseListOrMap` 还原 `List<T>`；非字符串旧数据、旧 `@class` 格式、无法解析内容返回 `null`；
- 普通 `put/get/computeIfAbsent` 仍为内存 `MapCacheHandler`，不走序列化信封。

### 10.5 Redis 值编解码

`TypedPayloadRedisSerializer`（Redisson `BaseCodec` 实现）：

- 值编码：`null` → 空字节数组；其余委托 `TypedPayloadUtils.serialize`，失败抛 `IOException`；
- 值解码：空字节 → `null`；其余委托 `TypedPayloadUtils.deserialize(bytes, Object.class)`，失败抛 `IOException`；
- 继承 `BaseCodec` 默认映射，key 与 value 使用同一编解码器：
  - String key 写成普通 JSON 字符串（带双引号），不套信封；与历史 `GenericJackson2JsonRedisSerializer` key 编码一致；
  - 非 String key 按根对象规则（Long 强制信封、非 final 信封）处理；
  - 使用 `StringCodec`/`CompositeCodec` 的组件（如 `RedisTaskStore`、`RedisMqRecorder`）键空间与默认 codec 隔离。

## 11. 兼容性、迁移与注意事项

### 11.1 旧普通 JSON 兼容

- 读取侧同时接受信封与旧无信封 JSON：字段自动反序列化器/`parsePlain` 按声明类型绑定；
- 旧普通 JSON 无法绑定抽象/接口类型时，期望类型可承载 Map 则回退 Map，否则返回 `null` 并 warn；
- 旧 `@class` default typing 格式（原 `CACHE_UTILS_SET`）不再还原类：`CacheUtils` 按未命中处理；`parseObjectOrMap` 可将其作为普通 Map 读取。
- 旧版本写入的集合/Map 缓存（缺少元素级 `type` 信封）读取时元素会回落为 `Map`/`LinkedHashMap`，升级到 v1.8 后需清理对应 Redis 缓存（或等待 TTL 过期）再依赖类型化读取；旧格式 MQ/广播消息同理不互认。

### 11.2 新旧格式不互认

- 新写入的信封数据无法被升级前旧节点按原 JSON 结构还原（字段值变成 `{type,payload}`）；
- MQ 广播、MQ JSON 负载、Redis 值、事件数据在滚动升级时需保证读写节点版本兼容（建议同步切换或短暂停机/清空相关队列与缓存）；
- 此前按旧错误格式写入的缓存（例如 `List<Long>` 内仍为裸字符串的信封）无法自动推断原类型，需清理对应缓存键或等待 TTL 过期。

### 11.3 HTTP 契约保护

- Boot 统一 mapper 未注册 `TypedPayloadAutoModule`，Controller 入参/出参、`AjaxResult` 不自动套信封；
- `AjaxResult` 标注 `@NoTypedPayload`，即便被内部 profile 序列化也不会对其自身属性自动套信封；
- HTTP 中仅显式 `@TypedPayload` 字段会套信封，需自行评估前端契约兼容性。

### 11.4 类型级 `@NoTypedPayload` 说明

类型级注解作用于该类型自身的属性序列化/反序列化（跳过其属性自动信封），不是全局子树开关；嵌套的其他类型仍按自身策略处理。HTTP 契约 mapper 本就不启用自动信封，因此前端返回结构不受影响。

## 12. 已知边界与限制

- 数组（`byte[]`、对象数组等）按当前策略保持 raw，不套元素信封；需多态元素时改用集合字段；
- 未被加入 `forced-types` 的 final 类型在无声明类型的容器/根读取中会按普通 JSON 值还原（如时间类型可能还原为 `String`、final DTO 可能还原为 `Map`）；如有需要请配置强制白名单；
- 旧无信封抽象类型字段无法自动实例化，只能降级 Map（字段声明类型无法承载 Map 时返回 `null`）；
- 默认 `IPayloadTypeResolver` 无类白名单，会按 FQCN 加载任意可解析类，不可信输入场景需替换为白名单/注册表实现；
- Map 的 key 始终按 JSON 键字符串处理，不做信封包装；非 String key 的强类型还原依赖 Jackson 键反序列化或目标类型声明；
- 类型化载荷模块当前未包含专门的自动化测试，修改协议规则后建议至少手工验证：根 POJO、接口字段、`List<Long>`、`List<Entity>`、旧普通 JSON 读取、类型缺失/非法时的 Map 兜底、Redis key 命中与 `CacheUtils` 回源。

## 13. 相关文件

| 文件 | 说明 |
| --- | --- |
| `common/src/main/java/com/tbs/common/data/envelope/TypedPayloadEnvelope.java` | 信封模型 |
| `common/src/main/java/com/tbs/common/data/envelope/TypedPayloadUtils.java` | 编解码与兜底入口 |
| `common/src/main/java/com/tbs/common/data/envelope/TypedPayloadTransformer.java` | 内部 `ITransformer` 实现 |
| `common/src/main/java/com/tbs/common/data/envelope/ITypedPayloadPolicy.java` | 策略 SPI |
| `common/src/main/java/com/tbs/common/data/envelope/SimpleTypedPayloadPolicy.java` | 默认策略 |
| `common/src/main/java/com/tbs/common/data/envelope/NoTypedPayload.java` | 排除注解 |
| `common/src/main/java/com/tbs/common/data/envelope/ITypedPayloadFormat.java` | 序列化适配 SPI |
| `common/src/main/java/com/tbs/common/data/envelope/IPayloadTypeResolver.java` | 类型解析 SPI |
| `common/src/main/java/com/tbs/common/data/envelope/jackson/` | Jackson 适配层 |
| `common/src/main/java/com/tbs/common/config/TypedPayloadConfig.java` | 策略装配 |
| `common/src/main/java/com/tbs/common/config/property/TypedPayloadProperty.java` | 配置属性 |
| `common/src/main/resources/META-INF/services/com.tbs.common.data.envelope.ITypedPayloadFormat` | SPI 默认实现注册 |
| `cache/cache-api/src/main/java/com/tbs/cache/CacheUtils.java` | `CACHE_UTILS_SET` 接入 |
| `redis-mod/src/main/java/com/tbs/redis/codec/TypedPayloadRedisSerializer.java` | Redis 值编解码器（Redisson `BaseCodec`） |
| `redis-mod/src/main/java/com/tbs/redis/config/BasicRedisConfig.java` | Redis 编解码器默认装配 |
| `async/src/main/java/com/tbs/broadcast/event/impl/SimpleEvent.java` | 事件 JSON 契约 |
| `async/src/main/java/com/tbs/broadcast/publisher/impl/SimpleDistributedAcceptedPublishResult.java` | 广播多态字段接入 |
| `docs/guideline/02-中间件模块开发规范.md` | 强制规范 2.8.4 |
| `docs/guideline/07-Code-Review检查清单.md` | Review 检查项 7.7 |
