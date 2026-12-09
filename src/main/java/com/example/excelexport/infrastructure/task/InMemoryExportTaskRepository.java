package com.example.excelexport.infrastructure.task;

import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * 导出任务只放在本进程的 {@link ConcurrentHashMap} 里。
 * 进程退出、重启或多实例部署后，任务号、进度和文件路径都会丢失。
 * 数据库只有 company_employee 一张表，所以这里不能改成落库。
 */
@Repository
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
}
