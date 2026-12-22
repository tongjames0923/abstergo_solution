package com.tbs.web.generic.form;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 泛化接口参数表单
 * <p>
 * 描述单次泛化调用中一个入参：名称、期望类型（用于远程方法签名匹配）、值，以及
 * {@code sort} 用于保证参数按声明顺序排列以匹配方法签名。
 * </p>
 *
 * @author abstergo
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
public class GenericParameterForm implements Serializable {
    private static final long serialVersionUID = 1L;
    /**
     * 参数名称
     */
    private String parameterName;

    /**
     * 期望的参数类型
     */
    private String exceptdClassName;

    /**
     * 参数值
     */
    private Serializable parameterValue;

    /**
     * 排序
     */
    private Integer sort;

}
