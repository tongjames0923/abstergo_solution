package com.tbs.common.config.property;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * 类型化载荷信封配置属性
 * <p>
 * 配置内部类型化序列化 profile 自动信封的排除类型/包清单（如前端契约类型、协议帧等），
 * 以及强制信封的基础类型白名单（默认内置 Long；用于全局 Jackson 定制改变了 JSON 值形态的类型）。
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

    /**
     * 额外强制套信封的基础类型全限定名列表（内置已包含 java.lang.Long/long）
     */
    private List<String> forcedTypes = new ArrayList<>();
}
