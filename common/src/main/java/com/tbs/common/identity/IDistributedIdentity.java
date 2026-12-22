package com.tbs.common.identity;

/**
 * 分布式身份契约（跨模块共享的节点/上下文身份）
 * <p>
 * 统一表达"我是谁（nodeId）+ 我处理哪个业务上下文（contextId）"，供 MQ 消费上下文、
 * 分布式事件总线、后台任务实例坐标等共用，避免同一身份在多个模块各定义一套。
 * 契约只暴露只读 getter，具体来源（配置 / 自动生成 / 厂商节点）由实现方决定。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public interface IDistributedIdentity {

    /**
     * 上下文ID：业务上下文身份，全局唯一规划
     *
     * @return 上下文ID
     */
    Long getContextId();

    /**
     * 节点ID：实例身份，多实例部署必须每台唯一
     *
     * @return 节点ID
     */
    String getNodeId();
}
