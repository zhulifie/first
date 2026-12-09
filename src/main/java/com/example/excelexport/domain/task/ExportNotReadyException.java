package com.example.excelexport.domain.task;

public class ExportNotReadyException extends RuntimeException {

    private final ExportTaskStatus status;

    public ExportNotReadyException(String taskId, ExportTaskStatus status) {
        super("任务尚未成功: " + taskId + "，当前状态: " + status);
        this.status = status;
    }

    public ExportTaskStatus getStatus() {
        return status;
    }
}
