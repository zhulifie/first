package com.example.excelexport.infrastructure.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 导出专用线程池，并打开 {@link EnableAsync}。
 * Bean 名称是 {@code exportTaskExecutor}，监听器上的 {@code @Async("exportTaskExecutor")} 指向它。
 * 不使用 Spring Boot 自动配置的 applicationTaskExecutor，也不使用 @Async 缺省的 SimpleAsyncTaskExecutor。
 */
@Configuration
@EnableAsync
public class ExportAsyncConfig {

    public static final String EXECUTOR_BEAN_NAME = "exportTaskExecutor";

    @Bean(name = EXECUTOR_BEAN_NAME)
    public ThreadPoolTaskExecutor exportTaskExecutor(
            @Value("${export.executor.core-pool-size:2}") int corePoolSize,
            @Value("${export.executor.max-pool-size:4}") int maxPoolSize,
            @Value("${export.executor.queue-capacity:100}") int queueCapacity,
            @Value("${export.executor.thread-name-prefix:excel-export-}") String threadNamePrefix) {
        if (corePoolSize < 1 || maxPoolSize < corePoolSize || queueCapacity < 0) {
            throw new IllegalArgumentException("导出线程池配置不合法: core=" + corePoolSize
                    + ", max=" + maxPoolSize + ", queue=" + queueCapacity);
        }
        if (threadNamePrefix == null || threadNamePrefix.trim().isEmpty()) {
            throw new IllegalArgumentException("导出线程名前缀不能为空");
        }
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(corePoolSize);
        executor.setMaxPoolSize(maxPoolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(threadNamePrefix.trim());
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.AbortPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(60);
        return executor;
    }
}
