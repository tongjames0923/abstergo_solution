package com.tbs.common.config.property;

import com.tbs.common.identity.DistributedIdentityUtil;
import com.tbs.common.util.base.StrUtil;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/**
 * 分布式实例身份（框架级 nodeId 持有者）
 * <p>
 * 绑定前缀 {@code tbs}（顶层 {@code node-id}），nodeId 支持显式配置（多实例部署每台唯一）；未配置时由
 * {@link DistributedIdentityUtil} 按"应用名+主机+端口"自动生成稳定标识（同机多实例以进程号区分，重启不变）。
 * 该 nodeId 是广播队列名、消费台账三元身份键、后台任务实例坐标的唯一来源。
 * contextId 由各 MQ 消费链路自行管理，不属于本组件职责。采用 {@code @Component} 直接注册，由 common 包扫描装配。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
@Data
@Component
@ConfigurationProperties("tbs")
public class DistributedIdentityProperty {

    /**
     * 环境配置，用于生成缺省节点标识
     */
    @Resource
    private Environment environment;

    /**
     * 实例标识：显式配置优先，为空时自动生成稳定标识
     */
    private String nodeId;

    /**
     * 启动初始化：配置优先，未配置时自动生成并固化节点标识
     */
    @PostConstruct
    public void initNodeId() {
        if (!StrUtil.isBlank(nodeId)) {
            this.nodeId = nodeId.trim();
            return;
        }
        this.nodeId = DistributedIdentityUtil.resolveNodeId(environment);
    }
}
