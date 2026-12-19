package com.tbs.shared.pojo.entity;

import com.tbs.service.template.entity.IBaseEntity;
import com.tbs.service.template.entity.ICommonCreateAuditable;
import com.tbs.service.template.entity.ICommonDeleteAuditable;
import com.tbs.service.template.entity.ICommonUpdateAuditable;
import com.tbs.sql.annotation.autofill.SqlAutoValue;
import com.tbs.sql.provider.impl.IdAutoProvider;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.Date;

@Getter
@Setter
@Entity
@Table(name = "t_system_i18n_message",
indexes = {
    @Index(name = "idx_message_key", columnList = "message_key"),
    @Index(name = "idx_message_locale", columnList = "message_locale")
}
)
public class SystemI18nMessageEntity
    implements IBaseEntity<Long>, ICommonCreateAuditable<Long>, ICommonUpdateAuditable<Long>,
    ICommonDeleteAuditable<Long> {

    @Id
    @Column(name = "id")
    @SqlAutoValue(insertOnly = true, value = IdAutoProvider.class)
    private Long id;

    /**
     * 消息键
     */
    @Column(name = "message_key")
    private String messageKey;

    /**
     * 消息内容
     */
    @Column(name = "message_value")
    private String messageValue;

    /**
     * 语言环境
     */
    @Column(name = "message_locale")
    private String messageLocale;

    /**
     * 标记位
     *
     * @see com.tbs.shared.enums.CommonFlagEnum
     */
    @Column(name = "flag")
    private Integer flag;

    @Column(name = "create_by")
    private Long createBy;

    @Column(name = "update_by")
    private Long updateBy;

    @Column(name = "delete_by")
    private Long deleteBy;

    @Column(name = "create_time")
    private Date createTime;

    @Column(name = "update_time")
    private Date updateTime;

    @Column(name = "delete_time")
    private Date deleteTime;

}
