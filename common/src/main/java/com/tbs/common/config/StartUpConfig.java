package com.tbs.common.config;

import cn.hutool.extra.spring.SpringUtil;
import com.tbs.common.IStartup;
import com.tbs.common.config.property.StartUpProperty;
import com.tbs.common.util.base.CollUtil;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.event.EventListener;
import org.springframework.core.Ordered;

import java.util.Collection;
import java.util.concurrent.CompletableFuture;

@Configuration
@Slf4j
public class StartUpConfig {

    @Resource
    private StartUpProperty startUpProperty;

    /**
     * 启动完成信号：{@link IStartup} 全部执行完毕或启动钩子被关闭后完成
     */
    private static final CompletableFuture<Void> STARTUP_COMPLETED = new CompletableFuture<>();

    /**
     * 在 {@link IStartup} 全部执行完成后执行指定任务
     * <p>
     * 若启动流程已完成，任务立即在当前线程执行。用于让依赖启动期初始化的组件（如 MQ 监听容器）延后启动，
     * 避免其早于单例初始化就开始消费。
     * </p>
     *
     * @param task 启动完成后要执行的任务，为 null 时忽略
     */
    public static void runAfterStartUp(Runnable task) {
        if (task == null) {
            return;
        }
        STARTUP_COMPLETED.whenComplete((result, error) -> {
            try {
                task.run();
            } catch (Exception e) {
                log.error("after startup task error", e);
            }
        });
    }

    /**
     * 标记启动流程已完成，放行全部延后任务
     */
    private static void markStartUpCompleted() {
        STARTUP_COMPLETED.complete(null);
    }

    /**
     * 启动钩子被关闭时在应用就绪后放行延后任务
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        if (!startUpProperty.isEnabled()) {
            markStartUpCompleted();
        }
    }

    private void realStartUp() {
        try {
            Collection<IStartup> startups = null;
            try {
                startups = SpringUtil.getBeansOfType(IStartup.class).values();
            } catch (Exception e) {
                log.error("startup error", e);
            }
            if (CollUtil.isEmpty(startups)) {
                return;
            }

            boolean optionalExecute = startUpProperty.isOptionalExecute();
            startups.stream().filter(a -> a != null).sorted((a1, a2) -> {

                int a11 = 0, a22 = 0;
                if (a1 instanceof Ordered) {
                    a11 = ((Ordered)a1).getOrder();
                }
                if (a2 instanceof Ordered) {
                    a22 = ((Ordered)a2).getOrder();
                }
                return Integer.compare(a11, a22);

            }).forEach(startup -> {
                if (!optionalExecute && startup.isOptional()) {
                    log.info("skip optional startup {}", startup.getClass().getSimpleName());
                    return;
                }
                log.info("starting {}", startup.getClass().getSimpleName());
                try {
                    startup.startUp();
                } catch (Exception e) {
                    log.error("startup error", e);
                } finally {
                    log.info("startup {} completed", startup.getClass().getSimpleName());
                }

            });
        } finally {
            markStartUpCompleted();
            log.info("startup totally completed");
        }
    }

    @Bean
    @ConditionalOnProperty(value = "tbs.start-up.enabled", havingValue = "true", matchIfMissing = true)
    ApplicationRunner startUp() {
        return new ApplicationRunner() {
            @Override
            public void run(ApplicationArguments args) throws Exception {
                if (startUpProperty.isAsync()) {
                    log.info("startup async");
                    Thread thread = new Thread(() -> {
                        realStartUp();
                    });
                    thread.start();
                } else {
                    log.info("startup sync");
                    realStartUp();
                }
            }
        };
    }
}
