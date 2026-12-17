package com.example.excelexport.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * export_task 的持久化对象，只在基础设施层使用。
 * 主键由应用生成（任务 id），所以用 {@link IdType#INPUT}，不依赖数据库自增。
 * status 存枚举名（如 QUEUED），与 domain 的 ExportTaskStatus 一一对应。
 */
@Data
@TableName("export_task")
public class ExportTaskDO {

    @TableId(type = IdType.INPUT)
    private String id;
    private Long ownerId;
    private String exportCode;
    private String scene;
    private String status;
    private Integer progressPercent;
    private String fileName;
    private String filePath;
    private Long fileSize;
    private String errorCode;
    private String errorMessage;
    private String queryParams;
    private Integer version;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
    private LocalDateTime finishedTime;
}
