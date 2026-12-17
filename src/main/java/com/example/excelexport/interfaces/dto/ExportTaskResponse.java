package com.example.excelexport.interfaces.dto;

/**
 * 提交和查询进度共用的响应。
 * 不返回服务器绝对路径和原始错误信息，只给文件名、大小和通用错误码。
 */
public class ExportTaskResponse {

    private final String taskId;
    private final String exportCode;
    private final String status;
    private final int progressPercent;
    private final String fileName;
    private final Long fileSize;
    private final String errorCode;
    private final String createdTime;
    private final String finishedTime;
    /** 文件过期时间；当前实现未设置过期清理，固定为 null。 */
    private final String expiresAt;

    public ExportTaskResponse(String taskId, String exportCode, String status, int progressPercent,
                              String fileName, Long fileSize, String errorCode,
                              String createdTime, String finishedTime, String expiresAt) {
        this.taskId = taskId;
        this.exportCode = exportCode;
        this.status = status;
        this.progressPercent = progressPercent;
        this.fileName = fileName;
        this.fileSize = fileSize;
        this.errorCode = errorCode;
        this.createdTime = createdTime;
        this.finishedTime = finishedTime;
        this.expiresAt = expiresAt;
    }

    public String getTaskId() { return taskId; }
    public String getExportCode() { return exportCode; }
    public String getStatus() { return status; }
    public int getProgressPercent() { return progressPercent; }
    public String getFileName() { return fileName; }
    public Long getFileSize() { return fileSize; }
    public String getErrorCode() { return errorCode; }
    public String getCreatedTime() { return createdTime; }
    public String getFinishedTime() { return finishedTime; }
    public String getExpiresAt() { return expiresAt; }
}
