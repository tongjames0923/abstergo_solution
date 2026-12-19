package com.tbs.shared.pojo.entity.oss;

import com.tbs.service.template.entity.IBaseEntity;
import com.tbs.sql.annotation.autofill.AutoSetDate;
import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

/**
 * OSS文件登记实体
 * <p>
 * 对应表sys_file，记录对象存储中每个对象的归属（桶、对象键、创建人）与内容指纹（大小、MD5）， 用于越权追溯、配额统计与孤儿对象比对。登记台账不等于业务数据，不做删除语义，
 * flag仅作状态标记（1-正常，0-已删除），故不标注{@code @LogicDeleteEntity}： 对象被删除后记录仍需保留对账，且同键重新上传需按主键覆盖更新而非插入新行。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Entity
@Table(name = "sys_file", indexes = {@Index(name = "idx_bucket_object", columnList = "bucket_name,object_key"),
    @Index(name = "idx_flag", columnList = "flag")})
@Data
@AllArgsConstructor
@NoArgsConstructor
public class SysFileEntity implements IBaseEntity<Long> {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID（雪花算法自动生成）
     */
    @Column(name = "id")
    @Id
    @SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)
    private Long id;

    /**
     * 实际存储桶名称（默认桶已解析，不存调用方传入的空值）
     */
    @Column(name = "bucket_name", length = 255)
    private String bucketName;

    /**
     * 存储对象键
     */
    @Column(name = "object_key", length = 512)
    private String objectKey;

    /**
     * 原始文件名
     */
    @Column(name = "original_name", length = 255)
    private String originalName;

    /**
     * 内容类型
     */
    @Column(name = "content_type", length = 255)
    private String contentType;

    /**
     * 文件字节数
     */
    @Column(name = "file_size")
    private Long fileSize;

    /**
     * 文件MD5（32位小写，上传时流式计算）
     */
    @Column(name = "md5", length = 32)
    private String md5;

    /**
     * 业务类型标识（调用方传入）
     */
    @Column(name = "biz_type", length = 64)
    private String bizType;

    /**
     * 创建者用户ID
     */
    @Column(name = "create_by")
    private Long createBy;

    /**
     * 创建时间
     */
    @Column(name = "create_time")
    @AutoSetDate
    private Date createTime;

    /**
     * 更新者用户ID
     */
    @Column(name = "update_by")
    private Long updateBy;

    /**
     * 更新时间
     */
    @Column(name = "update_time")
    @AutoSetDate
    private Date updateTime;

    /**
     * 数据状态标志：1-正常，0-已删除
     */
    @Column(name = "flag")
    private Integer flag;
}
