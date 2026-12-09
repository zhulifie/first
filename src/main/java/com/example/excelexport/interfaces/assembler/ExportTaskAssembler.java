package com.example.excelexport.interfaces.assembler;

import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.interfaces.dto.ExportTaskResponse;

import java.time.format.DateTimeFormatter;

public final class ExportTaskAssembler {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private ExportTaskAssembler() {
    }

    public static ExportTaskResponse toResponse(ExportTask task) {
        ExportTask.Snapshot snapshot = task.snapshot();
        String createdTime = snapshot.getCreatedTime() == null ? "" : snapshot.getCreatedTime().format(FORMATTER);
        return new ExportTaskResponse(
                snapshot.getTaskId(),
                snapshot.getExportCode(),
                snapshot.getStatus().name(),
                snapshot.getProgressPercent(),
                snapshot.getFilePath(),
                snapshot.getErrorMessage(),
                createdTime);
    }
}
