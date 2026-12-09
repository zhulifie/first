package com.example.excelexport.application.service;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportHandlerRegistry;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportFileMissingException;
import com.example.excelexport.domain.task.ExportNotReadyException;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskNotFoundException;
import com.example.excelexport.domain.task.ExportTaskRepository;
import com.example.excelexport.domain.task.ExportTaskStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.RejectedExecutionException;

/**
 * 导出用例。提交时只把任务放进内存并发布事件，不调用线程池的 execute。
 * 进度查询和下载与具体导出类型无关。
 */
@Service
public class ExportApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ExportApplicationService.class);

    private final ExportTaskRepository taskRepository;
    private final ExportHandlerRegistry handlerRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final FileStorage fileStorage;

    public ExportApplicationService(ExportTaskRepository taskRepository,
                                    ExportHandlerRegistry handlerRegistry,
                                    ApplicationEventPublisher eventPublisher,
                                    FileStorage fileStorage) {
        this.taskRepository = taskRepository;
        this.handlerRegistry = handlerRegistry;
        this.eventPublisher = eventPublisher;
        this.fileStorage = fileStorage;
    }

    public ExportTask submit(String exportCode, Object query) {
        if (exportCode == null || exportCode.trim().isEmpty()) {
            throw new IllegalArgumentException("导出类型不能为空");
        }
        PagedExportHandler<?, ?> handler = handlerRegistry.require(exportCode);
        if (query != null && handler.queryType() != null && !handler.queryType().isInstance(query)) {
            throw new IllegalArgumentException("查询参数类型不匹配，期望 " + handler.queryType().getName());
        }
        ExportTask task = ExportTask.queued(exportCode);
        taskRepository.save(task);
        try {
            eventPublisher.publishEvent(new ExportRequestedEvent(this, task.snapshot().getTaskId(), exportCode, query));
        } catch (RuntimeException ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            if (isRejected(ex)) {
                message = "导出线程池已满，请稍后重试";
            }
            task.fail(message);
            log.error("导出事件未能交给异步监听器, taskId={}", task.snapshot().getTaskId(), ex);
            if (!isRejected(ex)) {
                throw ex;
            }
        }
        log.info("已提交导出任务, taskId={}, exportCode={}, status={}",
                task.snapshot().getTaskId(), exportCode, task.snapshot().getStatus());
        return task;
    }

    public ExportTask requireTask(String taskId) {
        if (taskId == null || taskId.trim().isEmpty()) {
            throw new ExportTaskNotFoundException(taskId);
        }
        return taskRepository.findById(taskId.trim())
                .orElseThrow(() -> new ExportTaskNotFoundException(taskId));
    }

    public Path requireDownloadableFile(String taskId) {
        ExportTask.Snapshot snapshot = requireTask(taskId).snapshot();
        if (snapshot.getStatus() != ExportTaskStatus.SUCCESS) {
            throw new ExportNotReadyException(taskId, snapshot.getStatus());
        }
        Path path = fileStorage.resolve(snapshot.getFilePath());
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            throw new ExportFileMissingException(taskId);
        }
        return path;
    }

    private static boolean isRejected(Throwable ex) {
        Throwable current = ex;
        while (current != null) {
            if (current instanceof RejectedExecutionException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }
}
