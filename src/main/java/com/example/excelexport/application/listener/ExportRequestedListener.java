package com.example.excelexport.application.listener;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportHandlerRegistry;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.export.StreamingExcelExporter;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * 异步执行导出。必须由 Spring 代理调用，这样 {@link Async} 才会把方法丢进
 * {@code exportTaskExecutor}，而不是占用发布事件的请求线程。
 *
 * <p>这里用 {@link EventListener} 而不是事务事件监听：任务状态不在数据库事务里，
 * 没有事务时 {@code @TransactionalEventListener} 不会执行。
 */
@Component
public class ExportRequestedListener {

    private static final Logger log = LoggerFactory.getLogger(ExportRequestedListener.class);

    private final ExportHandlerRegistry handlerRegistry;
    private final StreamingExcelExporter streamingExcelExporter;
    private final ExportTaskRepository taskRepository;
    private final int pageSize;

    public ExportRequestedListener(ExportHandlerRegistry handlerRegistry,
                                   StreamingExcelExporter streamingExcelExporter,
                                   ExportTaskRepository taskRepository,
                                   @Value("${export.page-size:20}") int pageSize) {
        this.handlerRegistry = handlerRegistry;
        this.streamingExcelExporter = streamingExcelExporter;
        this.taskRepository = taskRepository;
        this.pageSize = pageSize;
    }

    @Async("exportTaskExecutor")
    @EventListener
    public void onExportRequested(ExportRequestedEvent event) {
        log.info("开始执行导出任务, taskId={}, exportCode={}, thread={}",
                event.getTaskId(), event.getExportCode(), Thread.currentThread().getName());
        try {
            PagedExportHandler<?, ?> handler = handlerRegistry.require(event.getExportCode());
            streamingExcelExporter.execute(event.getTaskId(), handler, event.getQuery(), pageSize);
        } catch (RuntimeException ex) {
            log.error("导出任务执行失败, taskId={}", event.getTaskId(), ex);
            markFailed(event.getTaskId(), ex);
        }
    }

    private void markFailed(String taskId, RuntimeException ex) {
        ExportTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            return;
        }
        String message = ex.getMessage();
        task.fail(message == null || message.trim().isEmpty() ? ex.getClass().getSimpleName() : message);
    }
}
