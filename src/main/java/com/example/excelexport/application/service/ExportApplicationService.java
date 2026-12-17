package com.example.excelexport.application.service;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportDefinitionRegistry;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.ExportScene;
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
 * 导出用例。提交时把任务落库（export_task 表）并发布事件，不调用线程池的 execute。
 * 任务绑定提交用户（ownerId），进度查询和下载只能查自己的任务，别人的统一按不存在处理。
 */
@Service
public class ExportApplicationService {

    private static final Logger log = LoggerFactory.getLogger(ExportApplicationService.class);

    private final ExportTaskRepository taskRepository;
    private final ExportDefinitionRegistry definitionRegistry;
    private final ApplicationEventPublisher eventPublisher;
    private final FileStorage fileStorage;

    public ExportApplicationService(ExportTaskRepository taskRepository,
                                    ExportDefinitionRegistry definitionRegistry,
                                    ApplicationEventPublisher eventPublisher,
                                    FileStorage fileStorage) {
        this.taskRepository = taskRepository;
        this.definitionRegistry = definitionRegistry;
        this.eventPublisher = eventPublisher;
        this.fileStorage = fileStorage;
    }

    public ExportTask submit(Long ownerId, String exportCode, Object query) {
        if (ownerId == null) {
            throw new IllegalArgumentException("提交导出必须登录");
        }
        if (exportCode == null || exportCode.trim().isEmpty()) {
            throw new IllegalArgumentException("导出类型不能为空");
        }
        // 三种场景的编码都在这里登记；未注册的编码抛出「未注册的导出类型」。
        Class<?> queryType = definitionRegistry.queryTypeOf(exportCode);
        if (query != null && queryType != null && !queryType.isInstance(query)) {
            throw new IllegalArgumentException("查询参数类型不匹配");
        }
        ExportScene scene = definitionRegistry.sceneOf(exportCode);
        ExportTask task = ExportTask.queued(ownerId, exportCode,
                scene == null ? null : scene.name(), describeQuery(query));
        taskRepository.save(task);
        String taskId = task.snapshot().getTaskId();
        try {
            eventPublisher.publishEvent(new ExportRequestedEvent(this, taskId, exportCode, query));
        } catch (RuntimeException ex) {
            String message = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
            String errorCode = "EXPORT_FAILED";
            if (isRejected(ex)) {
                message = "导出线程池已满，请稍后重试";
                errorCode = "EXPORT_REJECTED";
            }
            taskRepository.tryFail(taskId, errorCode, message);
            log.error("导出事件未能交给异步监听器, taskId={}", taskId, ex);
            if (!isRejected(ex)) {
                throw ex;
            }
            // 返回落库后的最新状态（FAILED），而不是提交时的内存快照。
            task = taskRepository.findById(taskId).orElse(task);
        }
        log.info("已提交导出任务, taskId={}, exportCode={}, ownerId={}, status={}",
                taskId, exportCode, ownerId, task.snapshot().getStatus());
        return task;
    }

    public ExportTask requireTask(String taskId, Long ownerId) {
        if (taskId == null || taskId.trim().isEmpty() || ownerId == null) {
            throw new ExportTaskNotFoundException(taskId);
        }
        return taskRepository.findByIdAndOwner(taskId.trim(), ownerId)
                .orElseThrow(() -> new ExportTaskNotFoundException(taskId));
    }

    public Path requireDownloadableFile(String taskId, Long ownerId) {
        ExportTask.Snapshot snapshot = requireTask(taskId, ownerId).snapshot();
        if (snapshot.getStatus() != ExportTaskStatus.SUCCESS) {
            throw new ExportNotReadyException(taskId, snapshot.getStatus());
        }
        Path path = fileStorage.resolve(snapshot.getFilePath());
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            throw new ExportFileMissingException(taskId);
        }
        return path;
    }

    /** 查询参数落库留痕（审计/排查用），不作为恢复执行的依据。 */
    private static String describeQuery(Object query) {
        if (query == null) {
            return null;
        }
        if (query instanceof EmployeeExportQuery) {
            EmployeeExportQuery q = (EmployeeExportQuery) query;
            String json = "{\"name\":" + jsonString(q.getName())
                    + ",\"department\":" + jsonString(q.getDepartment())
                    + ",\"position\":" + jsonString(q.getPosition())
                    + ",\"gender\":" + (q.getGender() == null ? "null" : q.getGender())
                    + ",\"status\":" + (q.getStatus() == null ? "null" : q.getStatus()) + "}";
            // 留痕文本截断，避免超长筛选参数让落库插入失败、提交直接 500。
            return json.length() > 1000 ? json.substring(0, 1000) : json;
        }
        String text = String.valueOf(query);
        return text.length() > 1000 ? text.substring(0, 1000) : text;
    }

    private static String jsonString(String value) {
        if (value == null) {
            return "null";
        }
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '"' || c == '\\') {
                sb.append('\\').append(c);
            } else if (c < 0x20) {
                sb.append(String.format("\\u%04x", (int) c));
            } else {
                sb.append(c);
            }
        }
        return sb.append('"').toString();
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
