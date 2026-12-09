package com.example.excelexport.domain.task;

public class ExportTaskNotFoundException extends RuntimeException {

    public ExportTaskNotFoundException(String taskId) {
        super("导出任务不存在: " + taskId);
    }
}
