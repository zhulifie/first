package com.example.excelexport.domain.export;

import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;
import com.example.excelexport.domain.task.ExportTaskStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

/**
 * 场景一：单 sheet 明细导出。按页查询、把这一页写入工作簿、更新进度，然后丢掉这一页。
 * 不把各页收集成一个大列表，也不一次查出全表。员工导出（{@code company-employee}）走这个方法。
 *
 * <p>另外两个场景各有自己的公共方法，循环各自写在自己的类里，不调用这里：
 * <ul>
 *   <li>多 sheet 导出：{@link MultiSheetStreamingExcelExporter#execute}</li>
 *   <li>统计报表导出（SQL 有 GROUP BY 等聚合）：{@link StatisticsReportExcelExporter#execute}</li>
 * </ul>
 */
public final class StreamingExcelExporter {

    private static final Logger log = LoggerFactory.getLogger(StreamingExcelExporter.class);

    private final FileStorage fileStorage;
    private final ExcelDocumentWriterFactory writerFactory;
    private final ExportTaskRepository taskRepository;

    public StreamingExcelExporter(FileStorage fileStorage,
                                  ExcelDocumentWriterFactory writerFactory,
                                  ExportTaskRepository taskRepository) {
        this.fileStorage = fileStorage;
        this.writerFactory = writerFactory;
        this.taskRepository = taskRepository;
    }

    public void execute(String taskId, PagedExportHandler<?, ?> handler, Object query, int pageSize) {
        ExportTask task = taskRepository.findById(taskId).orElse(null);
        if (task == null) {
            log.error("导出任务不存在, taskId={}", taskId);
            return;
        }
        if (task.snapshot().getStatus() != ExportTaskStatus.QUEUED) {
            log.warn("跳过非排队任务, taskId={}, status={}", taskId, task.snapshot().getStatus());
            return;
        }
        Path file = null;
        ExcelDocumentWriter writer = null;
        boolean written = false;
        try {
            if (!taskRepository.tryMarkRunning(taskId)) {
                log.warn("跳过非排队任务（重复事件或已被抢占）, taskId={}", taskId);
                return;
            }
            // 参数校验放在抢占成功之后：只有执行者能把自己的任务标失败，
            // 重复事件不能在原执行者 RUNNING 时把它打成 FAILED。
            if (pageSize <= 0) {
                throw new IllegalArgumentException("分页大小必须大于 0");
            }
            if (query != null && handler.queryType() != null && !handler.queryType().isInstance(query)) {
                throw new IllegalArgumentException("查询参数类型不匹配，期望 " + handler.queryType().getName());
            }
            long total = countOf(handler, query);
            if (total < 0L) {
                throw new IllegalStateException("导出总数不能为负数: " + total);
            }
            if (total > MultiSheetStreamingExcelExporter.XLSX_MAX_DATA_ROWS_PER_SHEET) {
                throw new IllegalStateException("导出行数 " + total + " 超过单 sheet 上限 "
                        + MultiSheetStreamingExcelExporter.XLSX_MAX_DATA_ROWS_PER_SHEET + "，请缩小查询范围");
            }
            file = fileStorage.allocate(buildFileName(handler, taskId));
            writer = writerFactory.open(file, handler.rowType(), handler.sheetName());
            long processed = 0L;
            int lastPercent = -1;
            if (total == 0L) {
                writer.write(Collections.emptyList());
            } else {
                int pageNo = 1;
                long maxPages = total / (long) pageSize + 2L;
                while (processed < total) {
                    if ((long) pageNo > maxPages) {
                        throw new IllegalStateException("分页次数异常，已停止导出");
                    }
                    List<?> page = pageOf(handler, query, pageNo, pageSize);
                    int size = page == null ? 0 : page.size();
                    if (size == 0) {
                        break;
                    }
                    if (size > pageSize) {
                        throw new IllegalStateException("分页结果行数超过 pageSize, size=" + size + ", pageSize=" + pageSize);
                    }
                    writer.write(page);
                    processed += size;
                    int percent = ExportProgress.percent(processed, total);
                    if (percent != lastPercent) {
                        taskRepository.updateProgress(taskId, percent);
                        lastPercent = percent;
                    }
                    log.debug("导出进度, taskId={}, processed={}, total={}, progress={}%",
                            taskId, processed, total, percent);
                    pageNo++;
                    // page 只在本轮循环里被引用。下一轮会被新的一页替换，不能把它加进总列表。
                }
                if (processed != total) {
                    // count 之后数据被删/改会少导出：不能报成功，抛错走失败清理。
                    throw new IllegalStateException("导出行数与总数不一致, processed=" + processed + ", total=" + total);
                }
            }
            written = true;
        } catch (Exception ex) {
            written = false;
            log.error("导出失败, taskId={}", taskId, ex);
            safeTryFail(taskId, errorCode(ex), errorMessage(ex));
        } catch (Error err) {
            written = false;
            log.error("导出发生严重错误, taskId={}", taskId, err);
            safeTryFail(taskId, "EXPORT_FAILED", err.getClass().getSimpleName());
            throw err;
        } finally {
            Throwable closeError = null;
            if (writer != null) {
                try {
                    writer.close();
                } catch (Throwable closeEx) {
                    written = false;
                    log.warn("关闭 Excel 失败, taskId={}", taskId, closeEx);
                    safeTryFail(taskId, "EXPORT_FAILED",
                            closeEx instanceof Exception ? errorMessage((Exception) closeEx)
                                    : closeEx.getClass().getSimpleName());
                    if (closeEx instanceof Error) {
                        closeError = closeEx;
                    }
                }
            }
            if (!written && file != null) {
                fileStorage.deleteQuietly(file);
            }
            if (closeError != null) {
                throw (Error) closeError;
            }
        }

        if (written) {
            try {
                String stored = fileStorage.complete(file);
                Long fileSize = null;
                try {
                    fileSize = java.nio.file.Files.size(file);
                } catch (Exception sizeEx) {
                    log.warn("读取导出文件大小失败, taskId={}", taskId, sizeEx);
                }
                String fileName = file.getFileName() == null ? null : file.getFileName().toString();
                if (!taskRepository.trySucceed(taskId, stored, fileName, fileSize)) {
                    log.warn("任务状态已变化，放弃标记成功并删除文件, taskId={}", taskId);
                    fileStorage.deleteQuietly(file);
                } else {
                    log.info("导出完成, taskId={}, fileName={}", taskId, fileName);
                }
            } catch (Exception ex) {
                log.error("保存导出文件失败, taskId={}", taskId, ex);
                safeTryFail(taskId, "EXPORT_FAILED", errorMessage(ex));
                fileStorage.deleteQuietly(file);
            }
        }
    }


    /** 标记失败本身不能再抛错掩盖原始异常或跳过文件清理，失败只记日志。 */
    private void safeTryFail(String taskId, String errorCode, String errorMessage) {
        try {
            taskRepository.tryFail(taskId, errorCode, errorMessage);
        } catch (RuntimeException markEx) {
            log.error("标记导出任务失败时出错, taskId={}", taskId, markEx);
        }
    }

    private static String buildFileName(PagedExportHandler<?, ?> handler, String taskId) {
        String prefix = handler.fileNamePrefix();
        if (prefix == null || prefix.trim().isEmpty()) {
            prefix = handler.code();
        }
        String safePrefix = prefix.replaceAll("[^a-zA-Z0-9-_]", "_");
        String safeTaskId = taskId == null ? "" : taskId.replaceAll("[^a-zA-Z0-9-]", "");
        return safePrefix + "-" + safeTaskId + ".xlsx";
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static long countOf(PagedExportHandler<?, ?> handler, Object query) {
        return ((PagedExportHandler) handler).count(query);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<?> pageOf(PagedExportHandler<?, ?> handler, Object query, int pageNo, int pageSize) {
        return ((PagedExportHandler) handler).fetchPage(query, pageNo, pageSize);
    }

    private static String errorCode(Exception ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage();
        if (message.contains("行数与总数不一致")) {
            return "EXPORT_ROW_COUNT_MISMATCH";
        }
        if (message.contains("超过单 sheet 上限")) {
            return "EXPORT_TOO_LARGE";
        }
        return "EXPORT_FAILED";
    }

    private static String errorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }
}
