package com.tbs.common.config.property;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 类型化载荷信封配置属性
 * <p>
 * 配置内部类型化序列化 profile 自动信封的排除类型/包清单（如前端契约类型、协议帧等）；
 * 与字段/类型上的 {@code @NoTypedPayload} 注解共同决定排除范围。
 * </p>
 *
 * @author abstergo
 * @since 1.0.0
 */
@Data
@ConfigurationProperties(prefix = "tbs.typed-payload")
public class TypedPayloadProperty {

    /**
     * 排除自动套信封的类型全限定名列表
     */
    private List<String> excludedTypes = new ArrayList<>();

    /**
     * 排除自动套信封的包名列表
     */
    private List<String> excludedPackages = new ArrayList<>();
}
