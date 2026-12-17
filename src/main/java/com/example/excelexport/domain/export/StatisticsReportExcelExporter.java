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
 * 统计报表导出的公共方法。SQL 里有 GROUP BY、SUM、COUNT 等分组聚合时用它。
 *
 * <p>分页的单位是分组之后的一行，不是原始明细：
 * <ul>
 *   <li>总数由 {@link StatisticsReportExportHandler#count(Object)} 给出，实现方用手写子查询统计分组后的行数；</li>
 *   <li>总页数：分组后行数为 0 时是 0，否则 {@code (分组后行数 + 每页条数 - 1) / 每页条数}；</li>
 *   <li>从第 1 页到总页数，逐页查询分组后的结果、写入报表 sheet、丢掉这一页。</li>
 * </ul>
 * 本方法不把明细装进内存分组，分组在数据库里完成。
 *
 * <p>这个类不调用 {@link StreamingExcelExporter} 或 {@link MultiSheetStreamingExcelExporter}，
 * 也不和它们共用分页循环。
 */
public final class StatisticsReportExcelExporter {

    private static final Logger log = LoggerFactory.getLogger(StatisticsReportExcelExporter.class);

    private final FileStorage fileStorage;
    private final ExcelDocumentWriterFactory writerFactory;
    private final ExportTaskRepository taskRepository;

    public StatisticsReportExcelExporter(FileStorage fileStorage,
                                         ExcelDocumentWriterFactory writerFactory,
                                         ExportTaskRepository taskRepository) {
        this.fileStorage = fileStorage;
        this.writerFactory = writerFactory;
        this.taskRepository = taskRepository;
    }

    public void execute(String taskId, StatisticsReportExportHandler<?, ?> handler, Object query, int pageSize) {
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
            // 参数校验放在抢占成功之后，重复事件不能把 RUNNING 任务打成 FAILED。
            if (pageSize <= 0) {
                throw new IllegalArgumentException("分页大小必须大于 0");
            }
            if (query != null && handler.queryType() != null && !handler.queryType().isInstance(query)) {
                throw new IllegalArgumentException("查询参数类型不匹配，期望 " + handler.queryType().getName());
            }

            // 分组之后的行数。
            long groupedTotal = countOf(handler, query);
            if (groupedTotal < 0L) {
                throw new IllegalStateException("导出总数不能为负数: " + groupedTotal);
            }
            if (groupedTotal > MultiSheetStreamingExcelExporter.XLSX_MAX_DATA_ROWS_PER_SHEET) {
                throw new IllegalStateException("导出行数 " + groupedTotal + " 超过单 sheet 上限 "
                        + MultiSheetStreamingExcelExporter.XLSX_MAX_DATA_ROWS_PER_SHEET + "，请缩小查询范围");
            }
            long totalPages = groupedTotal == 0L ? 0L : (groupedTotal + (long) pageSize - 1L) / (long) pageSize;
            log.info("统计报表导出开始, taskId={}, exportCode={}, groupedTotal={}, totalPages={}, pageSize={}",
                    taskId, handler.code(), groupedTotal, totalPages, pageSize);

            file = fileStorage.allocate(buildFileName(handler.fileNamePrefix(), handler.code(), taskId));
            writer = writerFactory.open(file, handler.rowType(), handler.sheetName());

            long processed = 0L;
            int lastPercent = -1;
            if (totalPages == 0L) {
                writer.write(Collections.emptyList());
            }
            for (int pageNo = 1; (long) pageNo <= totalPages; pageNo++) {
                List<?> page = pageOf(handler, query, pageNo, pageSize);
                int size = page == null ? 0 : page.size();
                if (size == 0) {
                    log.warn("统计报表分页结果为空，提前结束, taskId={}, pageNo={}", taskId, pageNo);
                    break;
                }
                if (size > pageSize) {
                    throw new IllegalStateException("分页结果行数超过 pageSize, size=" + size + ", pageSize=" + pageSize);
                }
                writer.write(page);
                processed += size;
                int percent = ExportProgress.percent(processed, groupedTotal);
                if (percent != lastPercent) {
                    taskRepository.updateProgress(taskId, percent);
                    lastPercent = percent;
                }
                log.debug("统计报表导出进度, taskId={}, pageNo={}/{}, processed={}, groupedTotal={}, progress={}%",
                        taskId, pageNo, totalPages, processed, groupedTotal, percent);
                // page 只在本轮循环里被引用，下一轮被新的一页替换。
            }
            if (processed != groupedTotal) {
                throw new IllegalStateException("导出行数与总数不一致, processed=" + processed
                        + ", total=" + groupedTotal);
            }
            written = true;
        } catch (Exception ex) {
            written = false;
            log.error("统计报表导出失败, taskId={}", taskId, ex);
            safeTryFail(taskId, errorCode(ex), errorMessage(ex));
        } catch (Error err) {
            written = false;
            log.error("统计报表导出发生严重错误, taskId={}", taskId, err);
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
                    log.info("统计报表导出完成, taskId={}, fileName={}", taskId, fileName);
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

    private static String buildFileName(String prefix, String code, String taskId) {
        String chosen = prefix;
        if (chosen == null || chosen.trim().isEmpty()) {
            chosen = code;
        }
        String safePrefix = chosen == null ? "export" : chosen.replaceAll("[^a-zA-Z0-9-_]", "_");
        String safeTaskId = taskId == null ? "" : taskId.replaceAll("[^a-zA-Z0-9-]", "");
        return safePrefix + "-" + safeTaskId + ".xlsx";
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static long countOf(StatisticsReportExportHandler<?, ?> handler, Object query) {
        return ((StatisticsReportExportHandler) handler).count(query);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<?> pageOf(StatisticsReportExportHandler<?, ?> handler, Object query, int pageNo, int pageSize) {
        return ((StatisticsReportExportHandler) handler).fetchPage(query, pageNo, pageSize);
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
