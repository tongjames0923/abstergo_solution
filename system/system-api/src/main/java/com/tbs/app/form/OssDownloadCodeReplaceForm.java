package com.tbs.app.form;

import lombok.Data;

import java.io.Serializable;

/**
 * OSS公开下载码文件置换表单
 * <p>
 * 用于保持下载码不变、仅替换其关联的OSS对象；
 * code与objectKey必填，bucket为空时由服务端解析默认桶
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
public class OssDownloadCodeReplaceForm implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 下载唯一码（必填）
     */
    private String code;

    /**
     * 置换后的存储对象键（必填）
     */
    private String objectKey;

    /**
     * 置换后的存储桶名（可选，缺省使用默认桶）
     */
    private String bucket;
}
