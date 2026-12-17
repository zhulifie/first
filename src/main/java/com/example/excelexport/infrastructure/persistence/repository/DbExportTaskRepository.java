package com.example.excelexport.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.infrastructure.persistence.dataobject.ExportTaskDO;
import com.example.excelexport.infrastructure.persistence.mapper.ExportTaskMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Repository;

import java.util.Locale;
import java.util.Optional;

/**
 * 导出任务落库实现，任务状态以数据库为准，进程重启后仍可查询。
 *
 * <p>状态转换不走“先查后改”，而是靠 {@link ExportTaskMapper} 里带前置状态条件的
 * 单条 UPDATE 做 CAS：更新行数为 1 才算抢占成功。重复投递的事件、并发的成功/失败
 * 回调里只有一个能改动状态，其余拿到 false 后直接放弃，避免重复执行或互相覆盖。</p>
 */
@Repository
public class DbExportTaskRepository implements ExportTaskRepository {

    private static final Logger log = LoggerFactory.getLogger(DbExportTaskRepository.class);

    /** error_code 列长，超长截断，避免落库时报 Data too long。 */
    private static final int MAX_ERROR_CODE_LENGTH = 64;
    /** error_message 列长，与 domain 的规范化保持一致。 */
    private static final int MAX_ERROR_MESSAGE_LENGTH = 500;
    private static final String DEFAULT_ERROR_CODE = "EXPORT_FAILED";
    private static final String DEFAULT_ERROR_MESSAGE = "导出失败";

    private final ExportTaskMapper exportTaskMapper;

    public DbExportTaskRepository(ExportTaskMapper exportTaskMapper) {
        this.exportTaskMapper = exportTaskMapper;
    }

    @Override
    public void save(ExportTask task) {
        if (task == null) {
            throw new IllegalArgumentException("task 不能为空");
        }
        exportTaskMapper.insert(toDO(task.snapshot()));
    }

    @Override
    public Optional<ExportTask> findById(String taskId) {
        if (!hasText(taskId)) {
            return Optional.empty();
        }
        ExportTaskDO row = exportTaskMapper.selectById(taskId);
        return row == null ? Optional.<ExportTask>empty() : Optional.of(toDomain(row));
    }

    @Override
    public Optional<ExportTask> findByIdAndOwner(String taskId, Long ownerId) {
        if (!hasText(taskId) || ownerId == null) {
            return Optional.empty();
        }
        LambdaQueryWrapper<ExportTaskDO> wrapper = new LambdaQueryWrapper<ExportTaskDO>();
        wrapper.eq(ExportTaskDO::getId, taskId);
        wrapper.eq(ExportTaskDO::getOwnerId, ownerId);
        ExportTaskDO row = exportTaskMapper.selectOne(wrapper);
        return row == null ? Optional.<ExportTask>empty() : Optional.of(toDomain(row));
    }

    @Override
    public boolean tryMarkRunning(String taskId) {
        return hasText(taskId) && exportTaskMapper.tryMarkRunning(taskId) == 1;
    }

    @Override
    public void updateProgress(String taskId, int percent) {
        if (!hasText(taskId)) {
            return;
        }
        // 封顶 99：100 只代表真正成功，由 trySucceed 写入，避免“进度满了却还在跑/已失败”。
        int safe = percent;
        if (safe < 0) {
            safe = 0;
        }
        if (safe > 99) {
            safe = 99;
        }
        exportTaskMapper.updateProgress(taskId, safe);
    }

    @Override
    public boolean trySucceed(String taskId, String filePath, String fileName, Long fileSize) {
        // 与领域对象/接口契约一致：禁止无文件的“成功”，也别让超长字段以 DB 异常形式失败。
        if (!hasText(filePath)) {
            throw new IllegalArgumentException("导出文件路径不能为空");
        }
        if (filePath.length() > 1024) {
            throw new IllegalArgumentException("导出文件路径过长");
        }
        if (fileName != null && fileName.length() > 255) {
            throw new IllegalArgumentException("导出文件名过长");
        }
        if (fileSize != null && fileSize.longValue() < 0L) {
            throw new IllegalArgumentException("导出文件大小不能为负数");
        }
        return hasText(taskId) && exportTaskMapper.trySucceed(taskId, filePath, fileName, fileSize) == 1;
    }

    @Override
    public boolean tryFail(String taskId, String errorCode, String errorMessage) {
        return hasText(taskId)
                && exportTaskMapper.tryFail(taskId, normalizeErrorCode(errorCode), normalizeErrorMessage(errorMessage)) == 1;
    }

    @Override
    public boolean tryFailFromQueued(String taskId, String errorCode, String errorMessage) {
        return hasText(taskId)
                && exportTaskMapper.tryFailFromQueued(taskId, normalizeErrorCode(errorCode),
                        normalizeErrorMessage(errorMessage)) == 1;
    }

    private static ExportTaskDO toDO(ExportTask.Snapshot snapshot) {
        ExportTaskDO row = new ExportTaskDO();
        row.setId(snapshot.getTaskId());
        row.setOwnerId(snapshot.getOwnerId());
        row.setExportCode(snapshot.getExportCode());
        row.setScene(snapshot.getScene());
        row.setStatus(snapshot.getStatus() == null ? null : snapshot.getStatus().name());
        row.setProgressPercent(snapshot.getProgressPercent());
        row.setFileName(snapshot.getFileName());
        row.setFilePath(snapshot.getFilePath());
        row.setFileSize(snapshot.getFileSize());
        row.setErrorCode(snapshot.getErrorCode());
        row.setErrorMessage(snapshot.getErrorMessage());
        row.setQueryParams(snapshot.getQueryParams());
        row.setVersion(snapshot.getVersion());
        row.setCreatedTime(snapshot.getCreatedTime());
        row.setUpdatedTime(snapshot.getUpdatedTime());
        row.setFinishedTime(snapshot.getFinishedTime());
        return row;
    }

    private static ExportTask toDomain(ExportTaskDO row) {
        return ExportTask.restore(
                row.getId(),
                row.getOwnerId(),
                row.getExportCode(),
                row.getScene(),
                parseStatus(row.getStatus()),
                row.getProgressPercent() == null ? 0 : row.getProgressPercent().intValue(),
                row.getFileName(),
                row.getFilePath(),
                row.getFileSize(),
                row.getErrorCode(),
                row.getErrorMessage(),
                row.getQueryParams(),
                row.getCreatedTime(),
                row.getUpdatedTime(),
                row.getFinishedTime(),
                row.getVersion() == null ? 0 : row.getVersion().intValue());
    }

    private static ExportTaskStatus parseStatus(String status) {
        if (!hasText(status)) {
            // 历史/异常数据 status 为空时按未开始处理，而不是让查询接口直接报错。
            return ExportTaskStatus.QUEUED;
        }
        try {
            return ExportTaskStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException e) {
            // 脏数据不能让查询接口 500；按失败处理并告警，等待人工修复该行。
            log.warn("export_task 存在未知状态值: {}", status);
            return ExportTaskStatus.FAILED;
        }
    }

    private static String normalizeErrorCode(String errorCode) {
        if (!hasText(errorCode)) {
            return DEFAULT_ERROR_CODE;
        }
        String text = errorCode.trim();
        return text.length() > MAX_ERROR_CODE_LENGTH ? text.substring(0, MAX_ERROR_CODE_LENGTH) : text;
    }

    /** 与 domain 的错误信息规范化保持一致：去换行、空值兜底、截断到列长。 */
    private static String normalizeErrorMessage(String errorMessage) {
        String text = errorMessage == null ? "" : errorMessage.replace('\r', ' ').replace('\n', ' ').trim();
        if (text.isEmpty()) {
            text = DEFAULT_ERROR_MESSAGE;
        }
        return text.length() > MAX_ERROR_MESSAGE_LENGTH ? text.substring(0, MAX_ERROR_MESSAGE_LENGTH) : text;
    }

    private static boolean hasText(String value) {
        return value != null && value.trim().length() > 0;
    }
}
