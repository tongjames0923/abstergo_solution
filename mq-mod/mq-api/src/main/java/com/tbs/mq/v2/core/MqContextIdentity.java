package com.tbs.mq.v2.core;

import com.tbs.common.error.AssertUtil;

/**
 * MQ消费上下文身份工具（v2 记录驱动模型 · contextId 契约约束）
 * <p>
 * 集中管理上下文ID（{@code IMqContext#getContextId()}）的段位规划与必填校验。contextId 代表"消费哪些业务"，
 * 由各链路显式配置（日志 20002 / CDC 20003 / 广播按业务分配 20000 段），是投递端路由与消费端归属的共同标识，
 * 不允许缺省派生——缺省会让不同业务撞入同一作用域，污染主记录与台账归属。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public final class MqContextIdentity {

    /**
     * 广播链路上下文ID基准值（20000 段内分配）
     */
    public static final long BROADCAST_BASE = 20010L;

    /**
     * 校验上下文ID已配置：为空即启动失败，避免多业务/多实例撞入同一作用域
     *
     * @param contextId 待校验的上下文ID
     * @return 非空上下文ID
     */
    public static Long require(Long contextId) {
        AssertUtil.isTrueSystemError(contextId != null).i18n("mq.v2.context.id.required").throwIt();
        return contextId;
    }

    /**
     * 私有构造：工具类不可实例化
     */
    private MqContextIdentity() {
    }
}
