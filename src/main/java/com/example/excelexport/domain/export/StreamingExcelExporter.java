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
        if (pageSize <= 0) {
            task.fail("分页大小必须大于 0");
            return;
        }
        if (query != null && handler.queryType() != null && !handler.queryType().isInstance(query)) {
            task.fail("查询参数类型不匹配，期望 " + handler.queryType().getName());
            return;
        }

        Path file = null;
        ExcelDocumentWriter writer = null;
        boolean written = false;
        try {
            task.markRunning();
            long total = Math.max(0L, countOf(handler, query));
            file = fileStorage.allocate(buildFileName(handler, taskId));
            writer = writerFactory.open(file, handler.rowType(), handler.sheetName());
            long processed = 0L;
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
                    writer.write(page);
                    processed += size;
                    task.updateProgress(ExportProgress.percent(processed, total));
                    log.info("导出进度, taskId={}, processed={}, total={}, progress={}%",
                            taskId, processed, total, task.snapshot().getProgressPercent());
                    pageNo++;
                    // page 只在本轮循环里被引用。下一轮会被新的一页替换，不能把它加进总列表。
                }
                if (processed == 0L) {
                    writer.write(Collections.emptyList());
                } else if (processed < total) {
                    log.warn("分页结果少于总数, taskId={}, processed={}, total={}", taskId, processed, total);
                }
            }
            written = true;
        } catch (Exception ex) {
            log.error("导出失败, taskId={}", taskId, ex);
            task.fail(errorMessage(ex));
        } finally {
            if (writer != null) {
                try {
                    writer.close();
                } catch (Exception closeEx) {
                    written = false;
                    log.warn("关闭 Excel 失败, taskId={}", taskId, closeEx);
                    task.fail(errorMessage(closeEx));
                }
            }
        }

        if (written) {
            try {
                String stored = fileStorage.complete(file);
                task.succeed(stored);
                log.info("导出完成, taskId={}, file={}", taskId, stored);
            } catch (Exception ex) {
                log.error("保存导出文件失败, taskId={}", taskId, ex);
                task.fail(errorMessage(ex));
                fileStorage.deleteQuietly(file);
            }
        } else if (file != null) {
            fileStorage.deleteQuietly(file);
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

    private static String errorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }
}
