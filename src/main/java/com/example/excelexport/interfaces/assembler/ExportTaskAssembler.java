package com.example.excelexport.interfaces.assembler;

import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.interfaces.dto.ExportTaskResponse;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class ExportTaskAssembler {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ExportTaskAssembler() {
    }

    public static ExportTaskResponse toResponse(ExportTask task) {
        ExportTask.Snapshot snapshot = task.snapshot();
        boolean success = snapshot.getStatus() == ExportTaskStatus.SUCCESS;
        boolean failed = snapshot.getStatus() == ExportTaskStatus.FAILED;
        return new ExportTaskResponse(
                snapshot.getTaskId(),
                snapshot.getExportCode(),
                snapshot.getStatus().name(),
                snapshot.getProgressPercent(),
                success ? snapshot.getFileName() : null,
                success ? snapshot.getFileSize() : null,
                failed ? snapshot.getErrorCode() : null,
                format(snapshot.getCreatedTime()),
                format(snapshot.getFinishedTime()),
                null);
    }

    private static String format(LocalDateTime time) {
        return time == null ? null : time.format(FORMATTER);
    }
}
