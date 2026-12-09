package com.example.excelexport.domain.task;

/**
 * 导出任务状态。任务只活在当前进程的内存里。
 */
public enum ExportTaskStatus {
    QUEUED,
    RUNNING,
    SUCCESS,
    FAILED
}
