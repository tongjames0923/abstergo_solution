package com.tbs.common.constant;

/**
 * 通用模块国际化常量
 * <p>
 * 集中收拢 common 模块中面向用户的 i18n 资源 key，避免调用方散落硬编码字符串魔法值。
 * key 对应资源文件见 {@code common/src/main/resources/messages-common.properties}（中文）
 * 与 {@code messages-common_en_US.properties}（英文），新增 key 须中英文两份同步维护。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
public final class CommonI18nConstant {

    private CommonI18nConstant() {
    }

    /* ===================== 通用消息 ===================== */

    /**
     * 无效参数提示：无效参数
     */
    public static final String INVALID_PARAMETER = "common.invalid.parameter";

    /* ===================== 通用提示 ===================== */

    /**
     * 参数非法通用提示：用于无法定位到具体字段校验消息的场景
     */
    public static final String COMMON_INVALID_PARAMETER = "common.invalid.parameter";

    /**
     * 服务器内部错误通用提示：用于无法向调用方说明具体原因的失败场景
     */
    public static final String COMMON_SERVER_ERROR = "common.server.error";

    /* ===================== 集合工具 ===================== */

    /**
     * 集合分片大小非正数校验提示：分割大小必须为正数
     */
    public static final String COLL_SPLIT_SIZE_POSITIVE = "common.coll.split.size.positive";

    /**
     * 集合原始数据源为空校验提示：原始集合不能为null
     */
    public static final String COMMON_ORIGINAL_REQUIRED = "common.coll.original.required";

    /* ===================== Bean 构建相关 ===================== */

    /**
     * Bean 构建失败提示：构建bean失败
     */
    public static final String BEAN_BUILD_FAILED = "bean.build.failed";

    /**
     * 缺少无参构造函数提示：没有无参构造函数
     */
    public static final String BEAN_NO_DEFAULT_CONSTRUCTOR = "bean.no.default.constructor";

    /* ===================== 代理执行相关 ===================== */

    /**
     * 代理执行异常提示：代理执行错误
     */
    public static final String DELEGATE_ERROR = "delegate.error";

    /**
     * 代理目标对象为空校验提示：delegateTarget不能为null
     */
    public static final String DELEGATE_TARGET_REQUIRED = "delegate.target.required";

    /**
     * 代理方法为空校验提示：method不能为null
     */
    public static final String DELEGATE_METHOD_REQUIRED = "delegate.method.required";

    /**
     * 代理提供者为空校验提示：provider不能为null
     */
    public static final String DELEGATE_PROVIDER_REQUIRED = "delegate.provider.required";

    /**
     * 代理消费者为空校验提示：consumer不能为null
     */
    public static final String DELEGATE_CONSUMER_REQUIRED = "delegate.consumer.required";

    /* ===================== SnowFlake 相关 ===================== */

    /**
     * SnowFlake 机器ID非法提示：SnowFlake 机器ID非法，范围0~{0}，当前值：{1}
     */
    public static final String SNOWFLAKE_WORKER_ID_INVALID = "snowflake.worker.id.invalid";

    /**
     * SnowFlake 数据中心ID非法提示：SnowFlake 数据中心ID非法，范围0~{0}，当前值：{1}
     */
    public static final String SNOWFLAKE_DATACENTER_ID_INVALID = "snowflake.datacenter.id.invalid";

    /**
     * SnowFlake 时钟回退提示：SnowFlake 系统时钟回退，禁止生成ID！上次时间戳：{0}，当前时间戳：{1}，差值：{2}ms
     */
    public static final String SNOWFLAKE_CLOCK_ROLLBACK = "snowflake.clock.rollback";

    /**
     * SnowFlake 时间戳溢出提示：SnowFlake 时间戳差值溢出！最大允许差值：{0}，当前差值：{1}
     */
    public static final String SNOWFLAKE_TIMESTAMP_OVERFLOW = "snowflake.timestamp.overflow";

    /**
     * SnowFlake 生成负数ID提示：SnowFlake 生成负数ID，时间戳溢出！tsDiff={0}, id={1}
     */
    public static final String SNOWFLAKE_NEGATIVE_ID = "snowflake.negative.id";

    /* ===================== UUID 池化包装相关 ===================== */

    /**
     * 被包装 UUID 生成器为空校验提示：UUID 生成器不能为 null
     */
    public static final String UUID_DELEGATE_REQUIRED = "common.uuid.delegate.required";

    /**
     * UUID 池化缓冲容量非法校验提示：缓冲容量必须为正数，当前值：{0}
     */
    public static final String UUID_BUFFER_SIZE_INVALID = "common.uuid.buffer.size.invalid";

    /**
     * UUID 池化填充阈值非法校验提示：阈值必须大于 0 且小于缓冲容量 {0}，当前值：{1}
     */
    public static final String UUID_REFILL_THRESHOLD_INVALID = "common.uuid.refill.threshold.invalid";

    /* ===================== 多来源对象提供器相关 ===================== */

    /**
     * 路由代理未命中目标实例提示（仅基本类型返回值场景下抛出）：
     * 未找到可用的服务实现，接口：{0}，路由策略：{1}，方法：{2}
     */
    public static final String ROUTING_TARGET_NOT_FOUND = "provider.routing.target.not.found";

    /**
     * 坐标寻址未命中提供者提示：未找到服务提供者，接口：{0}，business：{1}，version：{2}
     */
    public static final String ROUTING_NO_PROVIDER_FOR_COORDINATE = "provider.no.provider.for.coordinate";

    /**
     * 路由引用字段类型非接口校验提示：@RoutingRef 标注的字段类型必须是接口，字段：{0}#{1}
     */
    public static final String ROUTING_REF_TARGET_NOT_INTERFACE = "provider.routing.ref.target.not.interface";

    /**
     * 路由引用字段装配失败提示：@RoutingRef 注入绑定代理失败，字段：{0}#{1}，原因：{2}
     */
    public static final String ROUTING_REF_INJECT_FAILED = "provider.routing.ref.inject.failed";

    /**
     * 路由引用组件实例化失败提示：路由引用组件实例化失败，类型：{0}，原因：{1}
     */
    public static final String ROUTING_REF_INSTANTIATE_FAILED = "provider.routing.ref.instantiate.failed";

    /* ===================== 键式注册表相关 ===================== */

    /**
     * 注册表存储实现缺失校验提示：注册表存储实现不能为null
     */
    public static final String REGISTRY_STORE_REQUIRED = "common.registry.store.required";

    /**
     * 注册键缺失校验提示：注册键不能为null
     */
    public static final String REGISTRY_KEY_REQUIRED = "common.registry.key.required";

    /**
     * 注册值缺失校验提示：注册值不能为null
     */
    public static final String REGISTRY_VALUE_REQUIRED = "common.registry.value.required";

    /**
     * 键提取器缺失校验提示：键提取器不能为null
     */
    public static final String REGISTRY_KEY_EXTRACTOR_REQUIRED = "common.registry.key.extractor.required";

    /**
     * 唯一模式重复键校验提示：注册键重复，键：{0}
     */
    public static final String REGISTRY_DUPLICATE_KEY = "common.registry.duplicate.key";

    /* ===================== 统一注册中心相关 ===================== */

    /**
     * 来源标识缺失校验提示：来源标识 id 不能为空白
     */
    public static final String REGISTRY_SOURCE_ID_BLANK = "common.registry.source.id.blank";

    /**
     * 路由策略优先序为空校验提示：路由策略的来源优先序不能为空
     */
    public static final String REGISTRY_STRATEGY_PREFERENCE_EMPTY = "common.registry.strategy.preference.empty";

    /**
     * 路由策略未知名校验提示：未知的路由策略名：{0}
     */
    public static final String REGISTRY_STRATEGY_UNKNOWN = "common.registry.strategy.unknown";

    /**
     * 来源坐标缺失来源校验提示：来源坐标的来源不能为null
     */
    public static final String REGISTRY_COORDINATE_SOURCE_REQUIRED = "common.registry.coordinate.source.required";

    /**
     * 来源坐标缺失校验提示：来源坐标不能为null
     */
    public static final String REGISTRY_COORDINATE_REQUIRED = "common.registry.coordinate.required";

    /**
     * 注册条目接口键缺失校验提示：注册条目的接口键不能为null
     */
    public static final String REGISTRY_ENTRY_KEY_REQUIRED = "common.registry.entry.key.required";

    /**
     * 注册条目坐标缺失校验提示：注册条目的来源坐标不能为null
     */
    public static final String REGISTRY_ENTRY_COORDINATE_REQUIRED = "common.registry.entry.coordinate.required";

    /**
     * 注册条目实例标识缺失校验提示：注册条目的实例标识不能为null
     */
    public static final String REGISTRY_ENTRY_INSTANCE_KEY_REQUIRED = "common.registry.entry.instance.key.required";

    /**
     * 注册条目实例供给缺失校验提示：注册条目的实例供给器或实例不能为null
     */
    public static final String REGISTRY_ENTRY_SUPPLIER_REQUIRED = "common.registry.entry.supplier.required";

    /**
     * 路由代理工厂缺失校验提示：尚未装配路由代理工厂（阶段 3 接线提供）
     */
    public static final String REGISTRY_PROXY_FACTORY_ABSENT = "common.registry.proxy.factory.absent";

    /**
     * 懒贡献者缺失校验提示：登记的懒条目贡献者不能为null
     */
    public static final String REGISTRY_CONTRIBUTOR_REQUIRED = "common.registry.contributor.required";

    /**
     * CSV解析失败提示：不含底层异常原文，内部细节只进日志
     */
    public static final String TABLE_ADAPTER_CSV_PARSE_FAILED = "table.adapter.csv.parse.failed";

    /**
     * JSON解析失败提示：不含底层异常原文，内部细节只进日志
     */
    public static final String TABLE_ADAPTER_JSON_PARSE_FAILED = "table.adapter.json.parse.failed";

    /**
     * 表格数据写入失败提示：不含底层异常原文，内部细节只进日志
     */
    public static final String TABLE_ADAPTER_WRITE_FAILED = "table.adapter.write.failed";

    /* ===================== 类型化载荷信封 ===================== */

    /**
     * 类型化载荷为空校验提示：类型化载荷不能为空
     */
    public static final String TYPED_PAYLOAD_REQUIRED = "common.typed-payload.required";

    /**
     * 类型化载荷目标类型为空校验提示：目标类型不能为空
     */
    public static final String TYPED_PAYLOAD_EXPECTED_TYPE_REQUIRED = "common.typed-payload.expected-type.required";

    /**
     * 类型化载荷类型标识为空校验提示：类型化载荷类型不能为空
     */
    public static final String TYPED_PAYLOAD_TYPE_REQUIRED = "common.typed-payload.type.required";

    /**
     * 类型化载荷类型非法提示：类型化载荷类型无效：{0}
     */
    public static final String TYPED_PAYLOAD_TYPE_INVALID = "common.typed-payload.type.invalid";

    /**
     * 类型化载荷内容为空校验提示：类型化载荷内容不能为空
     */
    public static final String TYPED_PAYLOAD_PAYLOAD_REQUIRED = "common.typed-payload.payload.required";

    /**
     * 类型化载荷解析失败提示：类型化载荷解析失败
     */
    public static final String TYPED_PAYLOAD_PARSE_FAILED = "common.typed-payload.parse.failed";

    /**
     * 类型化载荷序列化实现缺失提示：未找到类型化载荷序列化实现
     */
    public static final String TYPED_PAYLOAD_FORMAT_MISSING = "common.typed-payload.format.missing";

    /**
     * 类型化载荷序列化失败提示：类型化载荷序列化失败
     */
    public static final String TYPED_PAYLOAD_SERIALIZE_FAILED = "common.typed-payload.serialize.failed";
}
