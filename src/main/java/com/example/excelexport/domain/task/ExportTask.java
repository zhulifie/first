package com.example.excelexport.domain.task;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 一次导出任务。任务记录落在数据库 export_task 表中（见 DbExportTaskRepository），
 * 这里的字段写入与读取都加锁，避免查询接口看见“已成功但进度仍是旧值”。
 *
 * <p>状态只允许合法转换：QUEUED -&gt; RUNNING、RUNNING -&gt; SUCCESS、
 * QUEUED/RUNNING -&gt; FAILED。终态（SUCCESS/FAILED）不能再被改写，
 * 重复事件或并发执行时只有一个能抢占成功。数据库层用条件更新实现同样的 CAS，
 * 本类的 try* 方法是同一套规则在领域对象上的表达。
 */
public final class ExportTask {

    private final String taskId;
    private final Long ownerId;
    private final String exportCode;
    private final String scene;
    private final String queryParams;
    private final LocalDateTime createdTime;
    private ExportTaskStatus status;
    private int progressPercent;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private String errorCode;
    private String errorMessage;
    private LocalDateTime updatedTime;
    private LocalDateTime finishedTime;
    private int version;

    private ExportTask(String taskId, Long ownerId, String exportCode, String scene, String queryParams,
                       ExportTaskStatus status, int progressPercent, String fileName, String filePath,
                       Long fileSize, String errorCode, String errorMessage, LocalDateTime createdTime,
                       LocalDateTime updatedTime, LocalDateTime finishedTime, int version) {
        this.taskId = taskId;
        this.ownerId = ownerId;
        this.exportCode = exportCode;
        this.scene = scene;
        this.queryParams = queryParams;
        this.status = status;
        this.progressPercent = progressPercent;
        this.fileName = fileName;
        this.filePath = filePath;
        this.fileSize = fileSize;
        this.errorCode = errorCode;
        this.errorMessage = errorMessage;
        this.createdTime = createdTime;
        this.updatedTime = updatedTime;
        this.finishedTime = finishedTime;
        this.version = version;
    }

    public static ExportTask queued(Long ownerId, String exportCode, String scene, String queryParams) {
        LocalDateTime now = LocalDateTime.now();
        return new ExportTask(UUID.randomUUID().toString(), ownerId, exportCode, scene, queryParams,
                ExportTaskStatus.QUEUED, 0, null, null, null, null, null, now, now, null, 0);
    }

    /** 兼容旧调用/测试：无归属、无场景的排队任务。生产提交必须走带 ownerId 的工厂方法。 */
    @Deprecated
    public static ExportTask queued(String exportCode) {
        return queued(null, exportCode, null, null);
    }

    /** 从持久化记录恢复任务。 */
    public static ExportTask restore(String taskId, Long ownerId, String exportCode, String scene,
                                     ExportTaskStatus status, int progressPercent, String fileName,
                                     String filePath, Long fileSize, String errorCode, String errorMessage,
                                     String queryParams, LocalDateTime createdTime, LocalDateTime updatedTime,
                                     LocalDateTime finishedTime, int version) {
        return new ExportTask(taskId, ownerId, exportCode, scene, queryParams,
                status == null ? ExportTaskStatus.QUEUED : status, progressPercent, fileName, filePath,
                fileSize, errorCode, errorMessage, createdTime, updatedTime, finishedTime, version);
    }

    /** QUEUED -&gt; RUNNING。不是排队状态时返回 false，调用方应直接跳过（重复事件）。 */
    public synchronized boolean tryMarkRunning() {
        if (this.status != ExportTaskStatus.QUEUED) {
            return false;
        }
        this.status = ExportTaskStatus.RUNNING;
        touch();
        return true;
    }

    public synchronized void markRunning() {
        if (!tryMarkRunning()) {
            throw new IllegalStateException("只有排队中的任务可以开始执行");
        }
    }

    /** 写入进度封顶 99%，100% 只在成功收尾时出现；进度只增不减。 */
    public synchronized void updateProgress(int percent) {
        if (this.status != ExportTaskStatus.RUNNING) {
            return;
        }
        int safe = percent;
        if (safe < 0) {
            safe = 0;
        }
        if (safe > 99) {
            safe = 99;
        }
        if (safe < this.progressPercent) {
            return;
        }
        this.progressPercent = safe;
        touch();
    }

    /** RUNNING -&gt; SUCCESS。filePath 为空直接抛错，禁止无文件的“成功”。 */
    public synchronized boolean trySucceed(String storedFilePath, String storedFileName, Long storedFileSize) {
        if (storedFilePath == null || storedFilePath.trim().isEmpty()) {
            throw new IllegalArgumentException("导出文件路径不能为空");
        }
        if (this.status != ExportTaskStatus.RUNNING) {
            return false;
        }
        this.filePath = storedFilePath;
        this.fileName = storedFileName;
        this.fileSize = storedFileSize;
        this.progressPercent = 100;
        this.errorCode = null;
        this.errorMessage = null;
        this.status = ExportTaskStatus.SUCCESS;
        this.finishedTime = LocalDateTime.now();
        touch();
        return true;
    }

    public synchronized boolean succeed(String storedFilePath) {
        String name = null;
        if (storedFilePath != null) {
            int slash = Math.max(storedFilePath.lastIndexOf('/'), storedFilePath.lastIndexOf('\\'));
            name = slash >= 0 ? storedFilePath.substring(slash + 1) : storedFilePath;
        }
        return trySucceed(storedFilePath, name, null);
    }

    /** QUEUED/RUNNING -&gt; FAILED。终态不覆盖。 */
    public synchronized boolean tryFail(String code, String message) {
        if (this.status != ExportTaskStatus.QUEUED && this.status != ExportTaskStatus.RUNNING) {
            return false;
        }
        this.errorCode = code == null || code.trim().isEmpty() ? "EXPORT_FAILED" : code.trim();
        this.errorMessage = normalize(message);
        this.status = ExportTaskStatus.FAILED;
        this.finishedTime = LocalDateTime.now();
        touch();
        return true;
    }

    /** 仅 QUEUED -> FAILED。监听器兜底用：任务一旦 RUNNING 就归执行者自己收尾，重复事件不能把它打成失败。 */
    public synchronized boolean tryFailFromQueued(String code, String message) {
        if (this.status != ExportTaskStatus.QUEUED) {
            return false;
        }
        return tryFail(code, message);
    }

    public synchronized boolean fail(String message) {
        return tryFail("EXPORT_FAILED", message);
    }

    public synchronized Snapshot snapshot() {
        return new Snapshot(taskId, ownerId, exportCode, scene, status, progressPercent, fileName, filePath,
                fileSize, errorCode, errorMessage, queryParams, createdTime, updatedTime, finishedTime, version);
    }

    private void touch() {
        this.updatedTime = LocalDateTime.now();
        this.version++;
    }

    static String normalize(String message) {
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
     * 给接口层和持久层看的稳定快照。filePath/errorMessage 是内部字段，
     * 接口响应不要原样返回（见 ExportTaskAssembler）。
     */
    public static final class Snapshot {
        private final String taskId;
        private final Long ownerId;
        private final String exportCode;
        private final String scene;
        private final ExportTaskStatus status;
        private final int progressPercent;
        private final String fileName;
        private final String filePath;
        private final Long fileSize;
        private final String errorCode;
        private final String errorMessage;
        private final String queryParams;
        private final LocalDateTime createdTime;
        private final LocalDateTime updatedTime;
        private final LocalDateTime finishedTime;
        private final int version;

        public Snapshot(String taskId, Long ownerId, String exportCode, String scene, ExportTaskStatus status,
                        int progressPercent, String fileName, String filePath, Long fileSize, String errorCode,
                        String errorMessage, String queryParams, LocalDateTime createdTime,
                        LocalDateTime updatedTime, LocalDateTime finishedTime, int version) {
            this.taskId = taskId;
            this.ownerId = ownerId;
            this.exportCode = exportCode;
            this.scene = scene;
            this.status = status;
            this.progressPercent = progressPercent;
            this.fileName = fileName;
            this.filePath = filePath;
            this.fileSize = fileSize;
            this.errorCode = errorCode;
            this.errorMessage = errorMessage;
            this.queryParams = queryParams;
            this.createdTime = createdTime;
            this.updatedTime = updatedTime;
            this.finishedTime = finishedTime;
            this.version = version;
        }

        public String getTaskId() { return taskId; }
        public Long getOwnerId() { return ownerId; }
        public String getExportCode() { return exportCode; }
        public String getScene() { return scene; }
        public ExportTaskStatus getStatus() { return status; }
        public int getProgressPercent() { return progressPercent; }
        public String getFileName() { return fileName; }
        public String getFilePath() { return filePath; }
        public Long getFileSize() { return fileSize; }
        public String getErrorCode() { return errorCode; }
        public String getErrorMessage() { return errorMessage; }
        public String getQueryParams() { return queryParams; }
        public LocalDateTime getCreatedTime() { return createdTime; }
        public LocalDateTime getUpdatedTime() { return updatedTime; }
        public LocalDateTime getFinishedTime() { return finishedTime; }
        public int getVersion() { return version; }
    }
}
