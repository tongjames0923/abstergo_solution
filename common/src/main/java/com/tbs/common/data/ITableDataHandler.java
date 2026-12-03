package com.tbs.common.data;

import com.tbs.common.data.structs.TableData;
import com.tbs.common.provider.IRouteMeta;
import com.tbs.common.provider.vo.InstanceMeta;

/**
 * 表格数据处理器
 */
public interface ITableDataHandler extends IRouteMeta {

    /**
     * 获取表格数据处理器ID
     *
     * @return
     */
    String getId();

    /**
     *
     * 获取表格数据处理器名称
     *
     * @return
     */
    String getName();

    /**
     * 处理表格数据
     *
     * @param table 表格数据
     */
    void handle(TableData table);

    /**
     * 获取导入示例模板
     *
     * <p>默认返回 null 表示该处理器不提供模板；需要模板的业务处理器覆写此方法，
     * 返回包含列名与示例行的 TableData，由数据处理控制器序列化为 CSV 文件下载。</p>
     *
     * @return 示例模板表格数据，null 表示不提供
     */
    default TableData getTemplate() {
        return null;
    }

    /**
     * 获取元信息
     */
    @Override
    default InstanceMeta getMeta() {
        return IRouteMeta.super.getMeta().setBusiness(getId());
    }
}
