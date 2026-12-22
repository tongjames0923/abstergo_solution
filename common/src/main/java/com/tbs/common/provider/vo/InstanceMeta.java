package com.tbs.common.provider.vo;

import lombok.Getter;

import java.io.Serializable;

/**
 * 实例元数据
 */
@Getter
public class InstanceMeta implements Serializable {
    private static final long serialVersionUID = 1L;

    /**
     * 业务线
     */
    private String business;

    /**
     * 版本
     */
    private String version;

    /**
     * 类全限定名
     */
    private String classFullName;

    /**
     * 节点ID：分布式实例身份（多实例部署每台唯一）
     */
    private String nodeId;

    public InstanceMeta setBusiness(String business) {
        this.business = business;
        return this;
    }

    public InstanceMeta setVersion(String version) {
        this.version = version;
        return this;
    }

    public InstanceMeta setClassFullName(String classFullName) {
        this.classFullName = classFullName;
        return this;
    }

    public InstanceMeta setNodeId(String nodeId) {
        this.nodeId = nodeId;
        return this;
    }
}
