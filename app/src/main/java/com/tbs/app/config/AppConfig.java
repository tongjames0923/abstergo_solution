package com.tbs.app.config;

import com.tbs.app.service.impl.token.CookieRefreshTokenService;
import com.tbs.app.web.DefaultUserLoginInfoService;
import com.tbs.common.i18n.AbstractMessageSourceProvider;
import com.tbs.logging.core.ILogRecorder;
import com.tbs.logging.rabbitmq.RabbitMqLoggingRecorder;
import com.tbs.schedule.RedisTaskStore;
import com.tbs.schedule.api.ScheduleTrigger;
import com.tbs.schedule.api.TaskStore;
import com.tbs.schedule.xxl.XxlJobScheduleTrigger;
import com.tbs.sql.datasource.interceptor.impl.ConnectionAdmissionLimiter;
import com.tbs.web.security.token.IRefreshTokenService;
import com.tbs.web.security.user.IUserLoginInfoService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 应用程序配置类
 * <p>
 * 该类负责配置应用程序的各种组件和服务，包括缓存、消息队列、定时任务等
 * </p>
 *
 * @author tongj
 * @since 1.0.0
 */
@Configuration
@Slf4j
public class AppConfig {

    /**
     * 数据库连接准入限流器：把单个数据源上同时在途（已放行、尚未归还）的连接请求数限制为 {@code maxWaiters}。
     * <p>
     * 这是并发下的秒拒软上限（瞬时可能略超），阈值设为非正数表示关闭该闸门。
     * 阈值由 {@code tbs.sql.conn-limit.max-waiters} 配置（构造入参为启动初始值）；运行期热更新
     * 交由 sql 侧字段上的 {@code @DynamicConfig} 注解与 common 的 DynamicConfigBinder 统一完成，无需重启。
     * 返回具名类型以便压测接口按拒绝原因读取计数。
     * </p>
     */
    @Bean
    public ConnectionAdmissionLimiter connectionAllowInterceptor(
        @Value("${tbs.sql.conn-limit.max-waiters:100}") int maxWaiters) {
        // 只保留「在途数上限 + 秒拒」这一个 Hikari 给不了的闸门；
        // 连接数与获取超时交回 Hikari（maximum-pool-size / connection-timeout）
        return new ConnectionAdmissionLimiter(maxWaiters);
    }

    @Bean
    public AbstractMessageSourceProvider appMessageSourceProvider() {
        return new AbstractMessageSourceProvider() {
            @Override
            public String getBasename() {
                return "i18n/messages-app";
            }
        };
    }

    @Bean
    public ILogRecorder loggerRecoreder() {
        return new RabbitMqLoggingRecorder("tbs.log.queue", "systemLog");
    }

    /**
     * 用户登录信息服务配置
     * <p>
     * 配置用户登录信息服务，用于处理用户登录相关的信息
     * </p>
     *
     * @return 用户登录信息服务实例
     */
    @Bean
    public IUserLoginInfoService userLoginInfoService() {
        return new DefaultUserLoginInfoService();
    }

    /**
     * 刷新令牌服务配置
     * <p>
     * 配置刷新令牌服务，用于处理用户令牌的刷新
     * </p>
     *
     * @return 刷新令牌服务实例
     */
    @Bean
    IRefreshTokenService refreshTokenService() {
        return new CookieRefreshTokenService();
    }

    @Bean
    public ScheduleTrigger xxlJobTrigger() {
        return new XxlJobScheduleTrigger();
    }

    @Bean
    TaskStore redisTaskStore() {
        return new RedisTaskStore();
    }
}

