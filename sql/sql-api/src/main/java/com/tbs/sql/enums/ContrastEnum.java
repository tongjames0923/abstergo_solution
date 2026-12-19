package com.tbs.sql.enums;

/**
 * 查询对比枚举类，定义了查询条件中可用的各种比较操作符。
 *
 * <p>该枚举定义查询条件中字段与值的比较方式，包括等值、范围、模糊、集合与子查询等类型。
 * 普通比较条件由方言提取器渲染为 SQL 操作符；子查询类值由 DSL 直接构造为 {@code rawSql}，本枚举仅作标记。</p>
 *
 * <h3>枚举值说明</h3>
 * <ul>
 *   <li>{@link #EQUAL}: 等于 {@code =}，单值比较</li>
 *   <li>{@link #NOT_EQUAL}: 不等于 {@code <>}，单值比较</li>
 *   <li>{@link #GREATER}: 大于 {@code >}</li>
 *   <li>{@link #LESS}: 小于 {@code <}</li>
 *   <li>{@link #GREATER_EQUAL}: 大于等于 {@code >=}</li>
 *   <li>{@link #LESS_EQUAL}: 小于等于 {@code <=}</li>
 *   <li>{@link #LIKE}: 双向模糊 {@code LIKE '%value%'}，框架自动补两侧通配符</li>
 *   <li>{@link #LLIKE}: 前缀匹配 {@code LIKE 'value%'}，对应 DSL 的 {@code leftLike}</li>
 *   <li>{@link #RLIKE}: 后缀匹配 {@code LIKE '%value'}，对应 DSL 的 {@code rightLike}</li>
 *   <li>{@link #NOT_LIKE}: 不匹配 {@code NOT LIKE}，框架不补通配符，需自行传入 {@code %}</li>
 *   <li>{@link #IN}: 包含于集合 {@code IN (...)}，值为集合类型</li>
 *   <li>{@link #NOT_IN}: 不包含于集合 {@code NOT IN (...)}，值为集合类型</li>
 *   <li>{@link #IS_NULL}: 为空 {@code IS NULL}，无需传值</li>
 *   <li>{@link #IS_NOT_NULL}: 不为空 {@code IS NOT NULL}，无需传值</li>
 *   <li>{@link #EXISTS}: 子查询存在 {@code EXISTS (...)}，由 DSL 写入 rawSql</li>
 *   <li>{@link #NOT_EXISTS}: 子查询不存在 {@code NOT EXISTS (...)}，由 DSL 写入 rawSql</li>
 *   <li>{@link #IN_SUBQUERY}: 字段值包含于子查询结果 {@code field IN (...)}，由 DSL 写入 rawSql</li>
 *   <li>{@link #NOT_IN_SUBQUERY}: 字段值不包含于子查询结果 {@code field NOT IN (...)}，由 DSL 写入 rawSql</li>
 * </ul>
 *
 * <h3>使用场景</h3>
 * <ul>
 *   <li>在 {@link com.tbs.sql.annotation.condition.QueryField} 注解中指定比较方式</li>
 *   <li>在 DSL 查询的 where 子句中由 {@code equal/like/in/exists} 等方法隐式指定</li>
 * </ul>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * // 在注解中使用
 * @QueryField(contrast = ContrastEnum.EQUAL)
 * private String field1;
 *
 * // 在DSL中使用
 * wrapper.query()
 *     .where()
 *     .equal(User::getStatus, 1)
 *     .like(User::getName, "test")
 *     .in(User::getAge, Arrays.asList(18, 20, 22))
 *     .exists(subQuery)
 *     .pour()
 *     .fetch();
 * }</pre>
 *
 * <h3>注意事项</h3>
 * <ul>
 *   <li>根据字段类型选择合适的比较操作符：单值用等于/范围类，集合用 IN 类，空值判断无需传值</li>
 *   <li>{@code LIKE}/{@code LLIKE}/{@code RLIKE} 由框架补 {@code %}；{@code NOT_LIKE} 需自行在值中带上 {@code %}</li>
 *   <li>{@code IN}/{@code NOT_IN} 需传集合；空集合当前渲染为 {@code (1=1)}（恒真），应在业务侧避免空集合条件</li>
 *   <li>四个子查询枚举值由 DSL 生成完整 SQL 片段，不要在普通条件中手工使用</li>
 * </ul>
 *
 * @author abstergo
 * @since 1.0.0
 * @see ConnectorEnum
 * @see com.tbs.sql.annotation.condition.QueryField
 */
public enum ContrastEnum {
    /** 等于：{@code =}，单值比较。 */
    EQUAL,
    /** 不等于：{@code <>}，单值比较。 */
    NOT_EQUAL,
    /** 大于：{@code >}。 */
    GREATER,
    /** 小于：{@code <}。 */
    LESS,
    /** 大于等于：{@code >=}。 */
    GREATER_EQUAL,
    /** 小于等于：{@code <=}。 */
    LESS_EQUAL,
    /** 为空：{@code IS NULL}，无需传值。 */
    IS_NULL,
    /** 不为空：{@code IS NOT NULL}，无需传值。 */
    IS_NOT_NULL,
    /** 后缀匹配：{@code LIKE '%value'}，对应 DSL 的 {@code rightLike}。 */
    RLIKE,
    /** 前缀匹配：{@code LIKE 'value%'}，对应 DSL 的 {@code leftLike}。 */
    LLIKE,
    /** 不匹配：{@code NOT LIKE}，不自动补通配符，值需自带 {@code %}。 */
    NOT_LIKE,
    /** 包含于集合：{@code IN (...)}，值为集合类型。 */
    IN,
    /** 不包含于集合：{@code NOT IN (...)}，值为集合类型。 */
    NOT_IN,
    /** 双向模糊：{@code LIKE '%value%'}，框架自动补两侧通配符。 */
    LIKE,
    /** 子查询存在：{@code EXISTS (...)}，SQL 片段由 DSL 写入 rawSql。 */
    EXISTS,
    /** 子查询不存在：{@code NOT EXISTS (...)}，SQL 片段由 DSL 写入 rawSql。 */
    NOT_EXISTS,
    /** 字段值包含于子查询结果：{@code field IN (...)}，SQL 片段由 DSL 写入 rawSql。 */
    IN_SUBQUERY,
    /** 字段值不包含于子查询结果：{@code field NOT IN (...)}，SQL 片段由 DSL 写入 rawSql。 */
    NOT_IN_SUBQUERY
}
