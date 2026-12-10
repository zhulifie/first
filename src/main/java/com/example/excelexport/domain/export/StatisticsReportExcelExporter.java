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

            // 分组之后的行数。
            long groupedTotal = Math.max(0L, countOf(handler, query));
            long totalPages = groupedTotal == 0L ? 0L : (groupedTotal + (long) pageSize - 1L) / (long) pageSize;
            log.info("统计报表导出开始, taskId={}, exportCode={}, groupedTotal={}, totalPages={}, pageSize={}",
                    taskId, handler.code(), groupedTotal, totalPages, pageSize);

            file = fileStorage.allocate(buildFileName(handler.fileNamePrefix(), handler.code(), taskId));
            writer = writerFactory.open(file, handler.rowType(), handler.sheetName());

            long processed = 0L;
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
                writer.write(page);
                processed += size;
                task.updateProgress(ExportProgress.percent(processed, groupedTotal));
                log.info("统计报表导出进度, taskId={}, pageNo={}/{}, processed={}, groupedTotal={}, progress={}%",
                        taskId, pageNo, totalPages, processed, groupedTotal, task.snapshot().getProgressPercent());
                // page 只在本轮循环里被引用，下一轮被新的一页替换。
            }
            if (totalPages > 0L && processed == 0L) {
                writer.write(Collections.emptyList());
            } else if (processed < groupedTotal) {
                log.warn("统计报表分页结果少于分组总数, taskId={}, processed={}, groupedTotal={}",
                        taskId, processed, groupedTotal);
            }
            written = true;
        } catch (Exception ex) {
            log.error("统计报表导出失败, taskId={}", taskId, ex);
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
                log.info("统计报表导出完成, taskId={}, file={}", taskId, stored);
            } catch (Exception ex) {
                log.error("保存导出文件失败, taskId={}", taskId, ex);
                task.fail(errorMessage(ex));
                fileStorage.deleteQuietly(file);
            }
        } else if (file != null) {
            fileStorage.deleteQuietly(file);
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

    private static String errorMessage(Exception ex) {
        String message = ex.getMessage();
        if (message == null || message.trim().isEmpty()) {
            return ex.getClass().getSimpleName();
        }
        return message;
    }
}
