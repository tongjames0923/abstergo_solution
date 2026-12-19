package com.tbs.mq.util;

import com.tbs.common.util.base.StrUtil;
import org.springframework.core.env.Environment;

import java.net.InetAddress;

/**
 * MQ 后台任务实例标识工具
 * <p>
 * 按「应用名 + 主机标识 + 端口」自动生成当前进程的实例标识，作为 {@code IRouteMeta} business 坐标的实例级前缀；
 * 各实例据此自述唯一坐标，供集中调度器经 RouteMeta RPC 获取后逐实例批量触发，横向扩容无需改配置。
 * </p>
 *
 * @author tongj
 * @since 2.0.0
 */
public final class MqInstanceIdUtil {

    /**
     * 默认应用名（未配置 spring.application.name 时）
     */
    private static final String DEFAULT_APP_NAME = "mq-db";

    /**
     * 非合法标识字符
     */
    private static final String ILLEGAL_CHAR_REGEX = "[^A-Za-z0-9._-]";

    private MqInstanceIdUtil() {
    }

    /**
     * 解析当前实例标识
     *
     * @param environment 环境配置，不能为空
     * @return 实例标识，格式 {@code <appName>.<host>.<port>}
     */
    public static String resolve(Environment environment) {
        String appName = environment.getProperty("spring.application.name", DEFAULT_APP_NAME);
        String host = resolveHost(environment);
        String port = resolvePort(environment);
        return sanitize(appName) + "." + sanitize(host) + "." + sanitize(port);
    }

    /**
     * 解析主机标识：优先主机名环境变量，其次本机主机名，最后回退 localhost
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
     * 解析实例端口：服务端口优先，其次 Dubbo 协议端口，均未固定时回退进程号区分同机实例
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
     * 替换非法字符，避免标识出现异常片段
     *
     * @param value 原始标识片段
     * @return 合法片段
     */
    private static String sanitize(String value) {
        String safe = StrUtil.isBlank(value) ? "unknown" : value.trim();
        return safe.replaceAll(ILLEGAL_CHAR_REGEX, "_");
    }
}
