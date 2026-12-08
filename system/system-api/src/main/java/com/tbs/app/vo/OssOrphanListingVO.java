package com.tbs.app.vo;

import lombok.Data;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

/**
 * OSS孤儿对象分页结果
 * <p>
 * 单页比对“存储中已有对象”与“登记台账已记录对象”后，仅返回未登记的孤儿对象摘要；
 * 分页游标沿用对象列表接口的nextMarker，调用方按需翻页，不提供任何删除动作
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
public class OssOrphanListingVO {

    /**
     * 本页未登记的对象
     */
    private List<OssOrphanObjectVO> objects = new ArrayList<>();

    /**
     * 是否还有下一页
     */
    private boolean truncated;

    /**
     * 下一页游标，truncated为true时有效
     */
    private String nextMarker;

    /**
     * 孤儿对象摘要
     */
    @Data
    public static class OssOrphanObjectVO {

        /**
         * 存储对象键
         */
        private String objectKey;

        /**
         * 对象字节数
         */
        private long fileSize;

        /**
         * 最后修改时间
         */
        private Date lastModified;
    }
}
