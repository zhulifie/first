package com.example.excelexport.infrastructure.config;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.listener.ExportRequestedListener;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringJUnitConfig(classes = {
        ExportAsyncConfig.class,
        ExportAsyncConfigurer.class,
        ExportAsyncConfigTest.AsyncProbe.class
})
@TestPropertySource(properties = {
        "export.executor.core-pool-size=1",
        "export.executor.max-pool-size=2",
        "export.executor.queue-capacity=8",
        "export.executor.thread-name-prefix=excel-export-"
})
public class ExportAsyncConfigTest {

    @Autowired
    private AsyncProbe asyncProbe;

    @Autowired
    private ThreadPoolTaskExecutor exportTaskExecutor;

    @Test
    public void asyncRunsOnTheConfiguredPool() throws Exception {
        assertEquals(1, exportTaskExecutor.getCorePoolSize());
        assertEquals(2, exportTaskExecutor.getMaxPoolSize());
        assertEquals(8, exportTaskExecutor.getQueueCapacity());
        assertEquals("excel-export-", exportTaskExecutor.getThreadNamePrefix());

        AtomicReference<String> threadName = new AtomicReference<String>();
        CountDownLatch latch = new CountDownLatch(1);
        asyncProbe.capture(threadName, latch);

        assertTrue(latch.await(5, TimeUnit.SECONDS), "异步方法没有执行");
        assertNotNull(threadName.get());
        assertTrue(threadName.get().startsWith("excel-export-"), threadName.get());
    }

    @Test
    public void listenerMethodIsAsyncOnTheSameExecutorBean() throws Exception {
        Method method = ExportRequestedListener.class.getMethod("onExportRequested", ExportRequestedEvent.class);
        Async async = method.getAnnotation(Async.class);
        assertNotNull(async);
        assertEquals(ExportAsyncConfig.EXECUTOR_BEAN_NAME, async.value());
        assertNotNull(method.getAnnotation(EventListener.class));
    }

    @Component
    static class AsyncProbe {
        @Async(ExportAsyncConfig.EXECUTOR_BEAN_NAME)
        public void capture(AtomicReference<String> threadName, CountDownLatch latch) {
            threadName.set(Thread.currentThread().getName());
            latch.countDown();
        }
    }
}
