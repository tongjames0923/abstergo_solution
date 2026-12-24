package com.tbs.app.form;

import lombok.Data;

import java.io.Serializable;

/**
 * 已发送消息分页查询表单
 * <p>
 * 管理端发送记录列表查询入参：按消息创建时间倒序分页，可按消息类型精确筛选、按标题关键字模糊筛选。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
public class PushMessageSentQueryForm implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 页码（缺省1，小于1时按1处理）
     */
    private Integer pageNum;

    /**
     * 每页条数（缺省20，上限100）
     */
    private Integer pageSize;

    /**
     * 消息类型筛选（可选，精确匹配）
     */
    private String msgType;

    /**
     * 标题关键字筛选（可选，模糊匹配）
     */
    private String keyword;
}
