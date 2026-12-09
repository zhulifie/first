package com.example.excelexport.domain.task;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 一次导出任务。字段写入与读取都加锁，避免查询接口看见“已成功但进度仍是旧值”。
 */
public final class ExportTask {

    private final String taskId;
    private final String exportCode;
    private final LocalDateTime createdTime;
    private ExportTaskStatus status;
    private int progressPercent;
    private String filePath;
    private String errorMessage;

    private ExportTask(String taskId, String exportCode, LocalDateTime createdTime) {
        this.taskId = taskId;
        this.exportCode = exportCode;
        this.createdTime = createdTime;
        this.status = ExportTaskStatus.QUEUED;
        this.progressPercent = 0;
    }

    public static ExportTask queued(String exportCode) {
        return new ExportTask(UUID.randomUUID().toString(), exportCode, LocalDateTime.now());
    }

    public synchronized void markRunning() {
        if (this.status != ExportTaskStatus.QUEUED) {
            throw new IllegalStateException("只有排队中的任务可以开始执行");
        }
        this.status = ExportTaskStatus.RUNNING;
    }

    public synchronized void updateProgress(int percent) {
        if (this.status != ExportTaskStatus.RUNNING) {
            return;
        }
        int safe = percent;
        if (safe < 0) {
            safe = 0;
        }
        if (safe > 100) {
            safe = 100;
        }
        if (safe < this.progressPercent) {
            return;
        }
        this.progressPercent = safe;
    }

    public synchronized void succeed(String storedFilePath) {
        this.filePath = storedFilePath;
        this.progressPercent = 100;
        this.errorMessage = null;
        this.status = ExportTaskStatus.SUCCESS;
    }

    public synchronized void fail(String message) {
        if (this.status == ExportTaskStatus.SUCCESS) {
            return;
        }
        this.errorMessage = normalize(message);
        this.status = ExportTaskStatus.FAILED;
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(taskId, exportCode, status, progressPercent, filePath, errorMessage, createdTime);
    }

    private static String normalize(String message) {
        String text = message == null ? "" : message.replace('\r', ' ').replace('\n', ' ').trim();
        if (text.isEmpty()) {
            text = "导出失败";
        }
        if (text.length() > 500) {
            return text.substring(0, 500);
        }
        return text;
    }

    /**
     * 给接口层看的稳定快照。
     */
    public static final class Snapshot {
        private final String taskId;
        private final String exportCode;
        private final ExportTaskStatus status;
        private final int progressPercent;
        private final String filePath;
        private final String errorMessage;
        private final LocalDateTime createdTime;

        public Snapshot(String taskId, String exportCode, ExportTaskStatus status, int progressPercent,
                        String filePath, String errorMessage, LocalDateTime createdTime) {
            this.taskId = taskId;
            this.exportCode = exportCode;
            this.status = status;
            this.progressPercent = progressPercent;
            this.filePath = filePath;
            this.errorMessage = errorMessage;
            this.createdTime = createdTime;
        }

        public String getTaskId() {
            return taskId;
        }

        public String getExportCode() {
            return exportCode;
        }

        public ExportTaskStatus getStatus() {
            return status;
        }

        public int getProgressPercent() {
            return progressPercent;
        }

        public String getFilePath() {
            return filePath;
        }

        public String getErrorMessage() {
            return errorMessage;
        }

        public LocalDateTime getCreatedTime() {
            return createdTime;
        }
    }
}
