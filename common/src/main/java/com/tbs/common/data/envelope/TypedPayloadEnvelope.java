package com.tbs.common.data.envelope;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 类型化载荷信封
 * <p>
 * 通用多态载荷的 JSON 线格式模型：{@code type} 承载实现类全限定名，{@code payload} 承载载荷的 JSON 对象内容，
 * 不依赖 Jackson 全局默认类型信息（default typing），也不污染载荷自身类型。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class TypedPayloadEnvelope implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 信封类型字段名
     */
    public static final String TYPE_KEY = "type";

    /**
     * 信封载荷字段名
     */
    public static final String PAYLOAD_KEY = "payload";

    /**
     * 载荷实现类全限定名
     */
    private String type;

    /**
     * 载荷 JSON 对象内容
     */
    private Object payload;
}
