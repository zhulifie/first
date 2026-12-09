package com.example.excelexport.infrastructure.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.AsyncConfigurer;

import java.util.concurrent.Executor;

/**
 * 把导出线程池设为整个应用里 @Async 的默认执行器。
 * 和线程池 Bean 分开放，避免 AsyncConfigurer 在线程池初始化完成前被回调。
 */
@Configuration
public class ExportAsyncConfigurer implements AsyncConfigurer {

    private static final Logger log = LoggerFactory.getLogger(ExportAsyncConfigurer.class);

    private final Executor exportTaskExecutor;

    public ExportAsyncConfigurer(@Qualifier(ExportAsyncConfig.EXECUTOR_BEAN_NAME) Executor exportTaskExecutor) {
        this.exportTaskExecutor = exportTaskExecutor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return exportTaskExecutor;
    }

    @Override
    public org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (ex, method, params) -> log.error("异步导出出现未捕获异常, method={}", method.getName(), ex);
    }
}
