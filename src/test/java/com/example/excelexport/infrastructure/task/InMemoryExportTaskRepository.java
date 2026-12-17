package com.example.excelexport.infrastructure.task;

import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 仅供测试使用的内存任务仓储，语义与数据库版一致（状态转换走领域对象的 CAS 方法）。
 * 生产环境使用 DbExportTaskRepository（export_task 表），不要把这个类注册成 Bean。
 */
public class InMemoryExportTaskRepository implements ExportTaskRepository {

    private final ConcurrentMap<String, ExportTask> tasks = new ConcurrentHashMap<String, ExportTask>();

    @Override
    public void save(ExportTask task) {
        tasks.put(task.snapshot().getTaskId(), task);
    }

    @Override
    public Optional<ExportTask> findById(String taskId) {
        if (taskId == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(tasks.get(taskId));
    }

    @Override
    public Optional<ExportTask> findByIdAndOwner(String taskId, Long ownerId) {
        Optional<ExportTask> task = findById(taskId);
        if (!task.isPresent() || ownerId == null || !ownerId.equals(task.get().snapshot().getOwnerId())) {
            return Optional.empty();
        }
        return task;
    }

    @Override
    public boolean tryMarkRunning(String taskId) {
        ExportTask task = tasks.get(taskId);
        return task != null && task.tryMarkRunning();
    }

    @Override
    public void updateProgress(String taskId, int percent) {
        ExportTask task = tasks.get(taskId);
        if (task != null) {
            task.updateProgress(percent);
        }
    }

    @Override
    public boolean trySucceed(String taskId, String filePath, String fileName, Long fileSize) {
        if (filePath == null || filePath.trim().isEmpty()) {
            throw new IllegalArgumentException("导出文件路径不能为空");
        }
        ExportTask task = tasks.get(taskId);
        return task != null && task.trySucceed(filePath, fileName, fileSize);
    }

    @Override
    public boolean tryFail(String taskId, String errorCode, String errorMessage) {
        ExportTask task = tasks.get(taskId);
        return task != null && task.tryFail(errorCode, errorMessage);
    }

    @Override
    public boolean tryFailFromQueued(String taskId, String errorCode, String errorMessage) {
        ExportTask task = tasks.get(taskId);
        return task != null && task.tryFailFromQueued(errorCode, errorMessage);
    }
}
