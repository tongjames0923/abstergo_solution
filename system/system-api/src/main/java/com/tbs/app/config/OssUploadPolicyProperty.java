package com.tbs.app.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.unit.DataSize;

import java.util.ArrayList;
import java.util.List;

/**
 * OSS上传治理配置属性类
 * <p>
 * 绑定tbs.oss.upload前缀，集中管理上传内容的大小上限与扩展名白名单；
 * 白名单为空表示不限制扩展名，默认值由application-tbs.yml提供，运维可按环境覆盖
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@Component
@ConfigurationProperties("tbs.oss.upload")
public class OssUploadPolicyProperty {

    /**
     * 单文件大小上限（支持1024MB写法），小于等于0表示不限制
     */
    private DataSize maxFileSize = DataSize.ofMegabytes(1024);

    /**
     * 允许上传的扩展名白名单（小写且不含点），为空表示不限制
     */
    private List<String> allowedExtensions = new ArrayList<>();
}
