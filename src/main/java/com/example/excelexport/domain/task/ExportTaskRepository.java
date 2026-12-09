package com.example.excelexport.domain.task;

import java.util.Optional;

/**
 * 导出任务仓储。本项目的实现只放在内存中，因为库里不能再加任务表。
 */
public interface ExportTaskRepository {

    void save(ExportTask task);

    Optional<ExportTask> findById(String taskId);
}
