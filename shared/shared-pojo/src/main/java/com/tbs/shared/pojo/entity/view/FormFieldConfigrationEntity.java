package com.tbs.shared.pojo.entity.view;

import com.tbs.service.template.entity.IIdentifiable;
import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Data;

import java.io.Serializable;

/**
 * 表单域配置表
 *
 * <p>定义表单中每个字段（域）的类型、属性名和标签等配置信息。</p>
 *
 * @author abstergo
 */
@Entity
@Table(name = "form_field_configration", indexes = {@Index(name = "gobal_index", columnList = "type,prop,label")})
@Data
public class FormFieldConfigrationEntity implements Serializable, IIdentifiable<Long> {
    private static final long serialVersionUID = 1L;

    /**
     * 表单域主键
     */
    @Column(name = "id")
    @Id
    @SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)
    private Long id;

    /**
     * 表单域组件类型
     */
    @Column(name = "type", length = 64)
    private String type;

    /**
     * 表单域对应属性名称
     */
    @Column(name = "prop", length = 64)
    private String prop;

    /**
     * 表单域标签
     */
    @Column(name = "label", length = 64)
    private String label;

}
