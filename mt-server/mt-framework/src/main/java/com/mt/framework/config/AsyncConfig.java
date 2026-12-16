package com.mt.framework.config;

import com.mt.framework.tenant.TenantAwareTaskDecorator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 异步线程池。
 * <p>
 * 两个池都必须挂 {@link TenantAwareTaskDecorator}，否则子线程丢失租户上下文
 * <ul>
 * <li>{@code mtExecutor}：业务异步（core 4 / max 8 / queue 500）；</li>
 * <li>{@code mtLogExecutor}：审计日志落库（core 2 / max 2 / queue 1000，队列满丢弃最旧）。</li>
 * </ul>
 *
 * @author shang
 */
@Configuration
public class AsyncConfig {

    public static final String BUSINESS_EXECUTOR = "mtExecutor";
    public static final String LOG_EXECUTOR = "mtLogExecutor";

    @Bean(BUSINESS_EXECUTOR)
    @Primary
    public ThreadPoolTaskExecutor businessExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(500);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("mt-async-");
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }

    @Bean(LOG_EXECUTOR)
    public ThreadPoolTaskExecutor logExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(1000);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("mt-log-");
        executor.setTaskDecorator(new TenantAwareTaskDecorator());
        // 审计降级可接受：队列满时丢弃最旧任务，绝不阻塞业务线程
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardOldestPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(5);
        executor.initialize();
        return executor;
    }
}
