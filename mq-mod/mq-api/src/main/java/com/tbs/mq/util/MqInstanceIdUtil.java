package com.tbs.mq.util;

import com.tbs.common.identity.DistributedIdentityUtil;
import org.springframework.core.env.Environment;

/**
 * MQ 后台任务实例标识工具（兼容委托）
 * <p>
 * 实例标识生成逻辑已上移至 common 的 {@link DistributedIdentityUtil}（作为分布式身份体系的一部分），
 * 本类保留旧调用入口向后兼容，避免破坏 mq-db / logging 等现有引用；新代码请直接使用 common 工具。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 * @deprecated 使用 {@link DistributedIdentityUtil#resolveNodeId(Environment)} 替代
 */
@Deprecated
public final class MqInstanceIdUtil {

    /**
     * 解析当前实例标识
     *
     * @param environment 环境配置，不能为空
     * @return 实例标识，格式 {@code <appName>.<host>.<port>}
     */
    public static String resolve(Environment environment) {
        return DistributedIdentityUtil.resolveNodeId(environment);
    }

    private MqInstanceIdUtil() {
    }
}
