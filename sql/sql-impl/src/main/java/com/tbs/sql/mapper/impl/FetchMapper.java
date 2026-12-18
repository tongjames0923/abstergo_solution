package com.tbs.sql.mapper.impl;

import cn.hutool.core.bean.copier.CopyOptions;
import com.tbs.common.util.base.BeanUtil;
import com.tbs.common.util.base.CollUtil;
import com.tbs.sql.builder.ISqlBuildContext;
import com.tbs.sql.builder.SqlDriver;
import com.tbs.sql.datasource.context.SqlSourceContext;
import com.tbs.sql.mapper.IRawSqlSelectMapper;
import com.tbs.sql.model.query.SqlQueryData;
import com.tbs.sql.service.QueryEngine;
import jakarta.annotation.Resource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 查询结果获取Mapper类，负责执行SQL查询并转换结果。
 *
 * <p>该类提供了执行SQL查询并获取结果的方法，支持查询列表和统计总数。
 * 内部使用 {@link IRawSqlSelectMapper} 执行SQL，并将结果转换为指定类型的对象。
 * 执行前按查询数据解析数据源标识并显式绑定路由上下文，使内部 Mapper 的连接路由与方言路由一致。</p>
 *
 * <h3>主要功能</h3>
 * <ul>
 *   <li>执行SQL查询并返回对象列表 {@link #fetch}</li>
 *   <li>执行SQL统计并返回总数 {@link #count}</li>
 *   <li>自动将Map结果转换为实体对象</li>
 * </ul>
 *
 * <h3>使用场景</h3>
 * <ul>
 *   <li>在SQL查询引擎中执行查询</li>
 *   <li>将SQL结果转换为实体对象</li>
 *   <li>执行分页查询</li>
 * </ul>
 *
 * @author abstergo
 * @since 2.0.0
 * @see IRawSqlSelectMapper
 * @see ISqlBuildContext
 * @see SqlDriver
 */
public class FetchMapper {
    @Resource
    private IRawSqlSelectMapper mapper;

    /**
     * 按查询上下文执行取数并转换结果。
     *
     * @param context SQL构建上下文
     * @param driver  SQL驱动器
     * @param tClass  结果实体类型
     * @param <T>     实体类型
     * @return 查询结果列表
     */
    public <T> List<T> fetch(ISqlBuildContext context, SqlDriver driver, Class<T> tClass) {
        SqlQueryData data = driver.getSqlQueryData(context);
        String dataSourceId = QueryEngine.getInstance().resolveDataSourceId(context, data);
        return SqlSourceContext.callWithExplicit(dataSourceId, () -> {
            List<Map<String, Object>> val = mapper.fetch(QueryEngine.getInstance().driveSql(context, data),
                context.getSqlParams());
            if (CollUtil.isNotEmpty(val)) {
                List<T> list = new ArrayList<>(val.size());
                for (Map<String, Object> map : val) {
                    list.add(BeanUtil.<T>mapToBean(map, tClass, true, CopyOptions.create()));
                }
                return list;
            }
            return new ArrayList<>();
        });
    }

    /**
     * 按查询上下文执行统计。
     *
     * @param context SQL构建上下文
     * @param driver  SQL驱动器
     * @return 记录数
     */
    public <T> Integer count(ISqlBuildContext context, SqlDriver driver) {
        SqlQueryData data = driver.getSqlQueryData(context);
        String dataSourceId = QueryEngine.getInstance().resolveDataSourceId(context, data);
        return SqlSourceContext.callWithExplicit(dataSourceId,
            () -> mapper.count(QueryEngine.getInstance().driveSql(context, data), context.getSqlParams()));
    }
}
