package com.example.excelexport.domain.task;

/**
 * 导出任务状态，持久化在 export_task.status。
 */
public enum ExportTaskStatus {
    QUEUED,
    RUNNING,
    SUCCESS,
    FAILED
}
