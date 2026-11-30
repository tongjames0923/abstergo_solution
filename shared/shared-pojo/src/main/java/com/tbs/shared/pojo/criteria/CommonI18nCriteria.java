package com.tbs.shared.pojo.criteria;

import com.tbs.shared.pojo.entity.SystemI18nMessageEntity;
import com.tbs.sql.annotation.LogicDeleteEntity;
import com.tbs.sql.annotation.condition.QueryField;
import com.tbs.sql.annotation.mapping.QueryMapping;
import com.tbs.sql.criteria.impl.DefaultEntityCriteria;
import com.tbs.sql.enums.ContrastEnum;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@LogicDeleteEntity(activeFlagValues = {1, -1})
public class CommonI18nCriteria extends DefaultEntityCriteria {

    @QueryMapping(value = "message_key")
    @QueryField(contrast = ContrastEnum.EQUAL)
    private String messageKeyEquals;

    @QueryMapping(value = "message_locale")
    @QueryField(contrast = ContrastEnum.EQUAL)
    private String messageLocaleEquals;

    @QueryMapping(value = "flag")
    @QueryField(contrast = ContrastEnum.EQUAL)
    private Integer flagEquals;

    public CommonI18nCriteria() {
        super(SystemI18nMessageEntity.class);
    }
}
