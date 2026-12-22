package com.tbs.common.identity;

import com.tbs.common.util.base.StrUtil;
import org.springframework.core.env.Environment;

import java.net.InetAddress;
import java.util.UUID;

/**
 * 分布式身份工具（节点标识生成与装配）
 * <p>
 * 统一解析实例 nodeId：优先使用显式配置；未配置时按"应用名 + 主机 + 端口"生成稳定标识（同实例重启不变），
 * 避免随机 UUID 导致重启后队列名/身份漂移。作为 {@code IDistributedIdentity} 体系的公共入口，
 * 供 MQ 消费上下文、广播桥接层、后台任务实例坐标等共用。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public final class DistributedIdentityUtil {

    /**
     * 默认应用名（未配置 spring.application.name 时）
     */
    private static final String DEFAULT_APP_NAME = "tbs-app";

    /**
     * 非合法标识字符
     */
    private static final String ILLEGAL_CHAR_REGEX = "[^A-Za-z0-9._-]";

    /**
     * 生成节点ID：按应用名+主机+端口生成稳定标识（同实例重启不变，同机多实例以进程号区分）
     *
     * @param environment 环境配置，为 null 时回退随机 UUID
     * @return 节点ID
     */
    public static String resolveNodeId(Environment environment) {
        if (environment == null) {
            return UUID.randomUUID().toString();
        }
        String appName = environment.getProperty("spring.application.name", DEFAULT_APP_NAME);
        String host = resolveHost(environment);
        String port = resolvePort(environment);
        return sanitize(appName) + "." + sanitize(host) + "." + sanitize(port);
    }

    /**
     * 解析主机标识
     *
     * @param environment 环境配置
     * @return 主机标识
     */
    private static String resolveHost(Environment environment) {
        String host = environment.getProperty("HOSTNAME");
        if (StrUtil.isBlank(host)) {
            host = environment.getProperty("COMPUTERNAME");
        }
        if (StrUtil.isBlank(host)) {
            host = environment.getProperty("spring.cloud.client.ip-address");
        }
        if (StrUtil.isBlank(host)) {
            try {
                host = InetAddress.getLocalHost().getHostName();
            } catch (Exception e) {
                host = "localhost";
            }
        }
        return host;
    }

    /**
     * 解析端口标识：服务端口优先，其次 Dubbo 端口，最后进程号
     *
     * @param environment 环境配置
     * @return 端口标识
     */
    private static String resolvePort(Environment environment) {
        String port = environment.getProperty("server.port");
        if (StrUtil.isBlank(port) || "0".equals(port.trim())) {
            port = environment.getProperty("dubbo.protocol.port");
        }
        if (StrUtil.isBlank(port) || "0".equals(port.trim())) {
            port = "pid-" + ProcessHandle.current().pid();
        }
        return port;
    }

    /**
     * 替换非法字符
     *
     * @param value 原始值
     * @return 合法标识
     */
    private static String sanitize(String value) {
        String safe = StrUtil.isBlank(value) ? "unknown" : value.trim();
        return safe.replaceAll(ILLEGAL_CHAR_REGEX, "_");
    }

    /**
     * 私有构造：工具类不可实例化
     */
    private DistributedIdentityUtil() {
    }
}
