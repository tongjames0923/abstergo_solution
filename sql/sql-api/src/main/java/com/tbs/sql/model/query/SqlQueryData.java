package com.tbs.sql.model.query;

import com.tbs.sql.builder.ISqlBuildContext;
import com.tbs.sql.model.group.GroupModel;
import com.tbs.sql.model.limit.LimitModel;
import com.tbs.sql.model.order.OrderInfo;
import com.tbs.sql.model.select.SelectInfoModel;
import com.tbs.sql.model.where.WhereCompose;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * SQL查询数据载体，封装一次查询所需的全部模型。
 *
 * <p>由 {@link com.tbs.sql.builder.SqlDriver} 从 {@link ISqlBuildContext} 中提取，
 * 包含 SELECT 信息、WHERE 条件、GROUP BY 分组、ORDER BY 排序、LIMIT 分页以及构建上下文。
 * SQL 引擎按方言分别提取各子句，再由组装器生成最终的 SELECT 语句。</p>
 *
 * <h3>主要功能</h3>
 * <ul>
 *   <li>承载 SELECT 查询信息 {@link #selectInfo}</li>
 *   <li>承载 WHERE 条件组合 {@link #sqlWhereInfo}</li>
 *   <li>承载 GROUP BY 分组字段 {@link #sqlGroups}</li>
 *   <li>承载 ORDER BY 排序信息 {@link #sqlOrders}</li>
 *   <li>承载 LIMIT 分页信息 {@link #sqlLimit}</li>
 *   <li>携带构建上下文 {@link #context}，供条件渲染、拦截与数据源路由使用</li>
 * </ul>
 *
 * <h3>使用示例</h3>
 * <pre>{@code
 * SqlQueryData data = driver.getSqlQueryData(context);
 * String sql = QueryEngine.getInstance().driveSql(context, data);
 * }</pre>
 *
 * <h3>注意事项</h3>
 * <ul>
 *   <li>通常由 {@code AbstractSqlDriver#getSqlQueryData(ISqlBuildContext)} 构造，无需手工组装</li>
 *   <li>无 GROUP BY、ORDER BY、LIMIT 子句时，对应字段可以为 null 或空集合，方言提取器按空片段处理</li>
 *   <li>上下文中的 SQL 参数供 WHERE 条件渲染使用，提取数据前应确保上下文有效</li>
 * </ul>
 *
 * @author abstergo
 * @since 2.0.0
 * @see com.tbs.sql.builder.SqlDriver
 * @see com.tbs.sql.builder.AbstractSqlDriver
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public final class SqlQueryData {
    /** SQL构建上下文，提供实体类、SQL参数与上下文参数，供条件渲染、拦截与数据源路由使用 */
    private ISqlBuildContext context;
    /** SELECT信息，封装原始SQL或表名、字段列表及数据源标识 */
    private SelectInfoModel selectInfo;
    /** GROUP BY分组字段列表，为空时不生成分组子句 */
    private List<GroupModel> sqlGroups;
    /** LIMIT分页信息，包含偏移量与获取数量；为空时不生成分页子句 */
    private LimitModel sqlLimit;
    /** ORDER BY排序信息列表，为空时不生成排序子句 */
    private List<OrderInfo> sqlOrders;
    /** WHERE条件组合，表示一对括号内的条件节点树 */
    private WhereCompose sqlWhereInfo;
}
