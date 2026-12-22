package com.tbs.common.identity;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

/**
 * 分布式身份值对象（{@link IDistributedIdentity} 的不可变数据载体）
 * <p>
 * 携带 contextId + nodeId，供不便于直接实现契约接口的场景（值传递、VO 内嵌、序列化留痕）使用；
 * 需要身份行为的类仍以实现 {@link IDistributedIdentity} 为主。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class DistributedIdentity implements IDistributedIdentity, Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 上下文ID
     */
    private Long contextId;

    /**
     * 节点ID
     */
    private String nodeId;
}
