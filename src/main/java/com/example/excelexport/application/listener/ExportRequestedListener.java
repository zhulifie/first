package com.example.excelexport.application.listener;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportDefinitionRegistry;
import com.example.excelexport.application.export.ExportHandlerRegistry;
import com.example.excelexport.domain.export.ExportScene;
import com.example.excelexport.domain.export.MultiSheetStreamingExcelExporter;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.export.StatisticsReportExcelExporter;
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
 *
 * <p>按导出编码所属的场景分发到对应的公共导出方法，三个方法各自有自己的分页循环：
 * <ul>
 *   <li>单 sheet 明细：{@link StreamingExcelExporter#execute}</li>
 *   <li>多 sheet：{@link MultiSheetStreamingExcelExporter#execute}</li>
 *   <li>统计报表：{@link StatisticsReportExcelExporter#execute}</li>
 * </ul>
 */
@Component
public class ExportRequestedListener {

    private static final Logger log = LoggerFactory.getLogger(ExportRequestedListener.class);

    private final ExportDefinitionRegistry definitionRegistry;
    private final ExportHandlerRegistry handlerRegistry;
    private final StreamingExcelExporter streamingExcelExporter;
    private final MultiSheetStreamingExcelExporter multiSheetStreamingExcelExporter;
    private final StatisticsReportExcelExporter statisticsReportExcelExporter;
    private final ExportTaskRepository taskRepository;
    private final int pageSize;

    public ExportRequestedListener(ExportDefinitionRegistry definitionRegistry,
                                   ExportHandlerRegistry handlerRegistry,
                                   StreamingExcelExporter streamingExcelExporter,
                                   MultiSheetStreamingExcelExporter multiSheetStreamingExcelExporter,
                                   StatisticsReportExcelExporter statisticsReportExcelExporter,
                                   ExportTaskRepository taskRepository,
                                   @Value("${export.page-size:20}") int pageSize) {
        this.definitionRegistry = definitionRegistry;
        this.handlerRegistry = handlerRegistry;
        this.streamingExcelExporter = streamingExcelExporter;
        this.multiSheetStreamingExcelExporter = multiSheetStreamingExcelExporter;
        this.statisticsReportExcelExporter = statisticsReportExcelExporter;
        this.taskRepository = taskRepository;
        this.pageSize = pageSize;
    }

    @Async("exportTaskExecutor")
    @EventListener
    public void onExportRequested(ExportRequestedEvent event) {
        log.info("开始执行导出任务, taskId={}, exportCode={}, thread={}",
                event.getTaskId(), event.getExportCode(), Thread.currentThread().getName());
        try {
            ExportScene scene = definitionRegistry.sceneOf(event.getExportCode());
            switch (scene) {
                case MULTI_SHEET:
                    multiSheetStreamingExcelExporter.execute(event.getTaskId(),
                            definitionRegistry.requireMultiSheet(event.getExportCode()), event.getQuery(), pageSize);
                    break;
                case STATISTICS_REPORT:
                    statisticsReportExcelExporter.execute(event.getTaskId(),
                            definitionRegistry.requireStatistics(event.getExportCode()), event.getQuery(), pageSize);
                    break;
                case SINGLE_SHEET:
                default:
                    PagedExportHandler<?, ?> handler = handlerRegistry.require(event.getExportCode());
                    streamingExcelExporter.execute(event.getTaskId(), handler, event.getQuery(), pageSize);
                    break;
            }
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
