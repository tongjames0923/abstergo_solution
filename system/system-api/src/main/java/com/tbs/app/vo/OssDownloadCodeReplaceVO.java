package com.tbs.app.vo;

import com.tbs.oss.downloadcode.OssDownloadCodeInfo;
import lombok.Data;

import java.io.Serializable;

/**
 * OSS公开下载码文件置换结果
 * <p>
 * 记录置换前的桶与对象键，配合接口操作日志形成旧值到新值的审计留痕；
 * current为置换后的下载码信息
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
public class OssDownloadCodeReplaceVO implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 置换前的存储桶名
     */
    private String oldBucket;

    /**
     * 置换前的存储对象键
     */
    private String oldObjectKey;

    /**
     * 置换后的下载码信息
     */
    private OssDownloadCodeInfo current;
}
