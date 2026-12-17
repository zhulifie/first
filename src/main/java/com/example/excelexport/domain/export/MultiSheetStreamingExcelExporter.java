package com.example.excelexport.domain.export;

import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskRepository;
import com.example.excelexport.domain.task.ExportTaskStatus;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 多 sheet 导出的公共方法。打开一个工作簿，按定义里的 sheet 列表逐个处理。
 *
 * <p>对每个 sheet，循环写在本方法内部：
 * <ol>
 *   <li>查这个 sheet 的总条数；</li>
 *   <li>算总页数：总条数为 0 时是 0，否则 {@code (总条数 + 每页条数 - 1) / 每页条数}；</li>
 *   <li>从第 1 页到总页数，逐页查询、写入当前 sheet、丢掉这一页。</li>
 * </ol>
 * 没有数据的 sheet 仍然新建出来并写出表头。
 *
 * <p>xlsx 单个 sheet 最多 1,048,576 行（含表头），数据行上限是 1,048,575。
 * 某个 sheet 的数据超过上限时，继续写到下一个 sheet，名称为「原名_2」「原名_3」……
 * 上限可配置（{@code export.sheet-max-data-rows}），测试时可以设成很小的值。
 *
 * <p>进度 = 已写入的所有 sheet 行数 / 所有 sheet 的总条数合计。
 *
 * <p>这个类不调用 {@link StreamingExcelExporter} 或 {@link StatisticsReportExcelExporter}，
 * 也不和它们共用分页循环。
 */
public final class MultiSheetStreamingExcelExporter {

    private static final Logger log = LoggerFactory.getLogger(MultiSheetStreamingExcelExporter.class);

    /** xlsx 单个 sheet 的数据行上限：1,048,576 行减去 1 行表头。 */
    public static final int XLSX_MAX_DATA_ROWS_PER_SHEET = 1_048_575;

    /** Excel sheet 名最长 31 个字符。 */
    private static final int MAX_SHEET_NAME_LENGTH = 31;

    private final FileStorage fileStorage;
    private final MultiSheetExcelWorkbookFactory workbookFactory;
    private final ExportTaskRepository taskRepository;
    private final int maxDataRowsPerSheet;

    public MultiSheetStreamingExcelExporter(FileStorage fileStorage,
                                            MultiSheetExcelWorkbookFactory workbookFactory,
                                            ExportTaskRepository taskRepository,
                                            int maxDataRowsPerSheet) {
        if (maxDataRowsPerSheet <= 0 || maxDataRowsPerSheet > XLSX_MAX_DATA_ROWS_PER_SHEET) {
            throw new IllegalArgumentException("export.sheet-max-data-rows 必须在 1 到 "
                    + XLSX_MAX_DATA_ROWS_PER_SHEET + " 之间，当前值: " + maxDataRowsPerSheet);
        }
        this.fileStorage = fileStorage;
        this.workbookFactory = workbookFactory;
        this.taskRepository = taskRepository;
        this.maxDataRowsPerSheet = maxDataRowsPerSheet;
    }

    public void execute(String taskId, MultiSheetExportDefinition<?> definition, Object query, int pageSize) {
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
        MultiSheetExcelWorkbook workbook = null;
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
            if (query != null && definition.queryType() != null && !definition.queryType().isInstance(query)) {
                throw new IllegalArgumentException("查询参数类型不匹配，期望 " + definition.queryType().getName());
            }
            List<? extends ExportSheet<?, ?>> sheets = definition.sheets();
            if (sheets == null || sheets.isEmpty()) {
                throw new IllegalArgumentException("多 sheet 导出至少要定义一个 sheet");
            }

            // 先把每个 sheet 的总条数查出来，合计作为进度的分母。
            long[] sheetTotals = new long[sheets.size()];
            long grandTotal = 0L;
            for (int i = 0; i < sheets.size(); i++) {
                sheetTotals[i] = countOf(sheets.get(i), query);
                if (sheetTotals[i] < 0L) {
                    throw new IllegalStateException("导出总数不能为负数: " + sheetTotals[i]);
                }
                grandTotal += sheetTotals[i];
            }
            log.info("多 sheet 导出开始, taskId={}, exportCode={}, sheets={}, grandTotal={}, pageSize={}, maxDataRowsPerSheet={}",
                    taskId, definition.code(), sheets.size(), grandTotal, pageSize, maxDataRowsPerSheet);

            file = fileStorage.allocate(buildFileName(definition.fileNamePrefix(), definition.code(), taskId));
            workbook = workbookFactory.open(file);

            long processed = 0L;
            int lastPercent = -1;
            int nextSheetNo = 0;
            Set<String> usedSheetNames = new HashSet<String>();

            for (int i = 0; i < sheets.size(); i++) {
                ExportSheet<?, ?> sheet = sheets.get(i);
                long sheetTotal = sheetTotals[i];
                long totalPages = sheetTotal == 0L ? 0L : (sheetTotal + (long) pageSize - 1L) / (long) pageSize;

                SheetCursor cursor = new SheetCursor(sheet.sheetName(), sheet.rowType(), nextSheetNo, usedSheetNames);
                nextSheetNo = cursor.openFirst(workbook);

                if (totalPages == 0L) {
                    // 没有数据的 sheet 也要出现，并带上表头。EasyExcel 只有在 write 时才真正建 sheet，所以写一个空列表。
                    workbook.write(Collections.emptyList());
                }
                long sheetProcessed = 0L;
                for (int pageNo = 1; (long) pageNo <= totalPages; pageNo++) {
                    List<?> page = pageOf(sheet, query, pageNo, pageSize);
                    int size = page == null ? 0 : page.size();
                    if (size == 0) {
                        log.warn("分页结果为空，提前结束该 sheet, taskId={}, sheet={}, pageNo={}",
                                taskId, sheet.sheetName(), pageNo);
                        break;
                    }
                    if (size > pageSize) {
                        throw new IllegalStateException("分页结果行数超过 pageSize, size=" + size + ", pageSize=" + pageSize);
                    }
                    // 一页数据可能跨过单个 sheet 的行数上限，按剩余容量切开，分别写到当前 sheet 和下一个 sheet。
                    int from = 0;
                    while (from < size) {
                        int capacity = maxDataRowsPerSheet - cursor.rowsInCurrentPhysicalSheet;
                        if (capacity <= 0) {
                            nextSheetNo = cursor.openNext(workbook);
                            capacity = maxDataRowsPerSheet;
                        }
                        int to = Math.min(size, from + capacity);
                        workbook.write(new ArrayList<Object>(page.subList(from, to)));
                        cursor.rowsInCurrentPhysicalSheet += (to - from);
                        from = to;
                    }
                    sheetProcessed += size;
                    processed += size;
                    int percent = ExportProgress.percent(processed, grandTotal);
                    if (percent != lastPercent) {
                        taskRepository.updateProgress(taskId, percent);
                        lastPercent = percent;
                    }
                    log.debug("多 sheet 导出进度, taskId={}, sheet={}, pageNo={}/{}, sheetProcessed={}, sheetTotal={}, processed={}, grandTotal={}, progress={}%",
                            taskId, sheet.sheetName(), pageNo, totalPages, sheetProcessed, sheetTotal,
                            processed, grandTotal, percent);
                    // page 只在本轮循环里被引用，下一轮被新的一页替换。
                }
                if (sheetProcessed != sheetTotal) {
                    // count 之后数据变化会少/多导出：不能报成功，抛错走失败清理。
                    throw new IllegalStateException("导出行数与总数不一致, sheet=" + sheet.sheetName()
                            + ", processed=" + sheetProcessed + ", total=" + sheetTotal);
                }
            }
            written = true;
        } catch (Exception ex) {
            written = false;
            log.error("多 sheet 导出失败, taskId={}", taskId, ex);
            safeTryFail(taskId, errorCode(ex), errorMessage(ex));
        } catch (Error err) {
            written = false;
            log.error("多 sheet 导出发生严重错误, taskId={}", taskId, err);
            safeTryFail(taskId, "EXPORT_FAILED", err.getClass().getSimpleName());
            throw err;
        } finally {
            Throwable closeError = null;
            if (workbook != null) {
                try {
                    workbook.close();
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
                    log.info("多 sheet 导出完成, taskId={}, fileName={}", taskId, fileName);
                }
            } catch (Exception ex) {
                log.error("保存导出文件失败, taskId={}", taskId, ex);
                safeTryFail(taskId, "EXPORT_FAILED", errorMessage(ex));
                fileStorage.deleteQuietly(file);
            }
        }
    }

    /**
     * 一个逻辑 sheet 当前写到了哪个物理 sheet，以及这个物理 sheet 已经写了多少数据行。
     */
    private static final class SheetCursor {
        private final String baseName;
        private final Class<?> rowType;
        private final Set<String> usedNames;
        private int nextSheetNo;
        private int part = 0;
        private int rowsInCurrentPhysicalSheet = 0;

        private SheetCursor(String baseName, Class<?> rowType, int nextSheetNo, Set<String> usedNames) {
            this.baseName = baseName;
            this.rowType = rowType;
            this.nextSheetNo = nextSheetNo;
            this.usedNames = usedNames;
        }

        private int openFirst(MultiSheetExcelWorkbook workbook) {
            part = 1;
            String name = uniqueName(baseName, null);
            workbook.startSheet(nextSheetNo, name, rowType);
            rowsInCurrentPhysicalSheet = 0;
            nextSheetNo++;
            return nextSheetNo;
        }

        private int openNext(MultiSheetExcelWorkbook workbook) {
            part++;
            String name = uniqueName(baseName, "_" + part);
            workbook.startSheet(nextSheetNo, name, rowType);
            rowsInCurrentPhysicalSheet = 0;
            nextSheetNo++;
            return nextSheetNo;
        }

        /**
         * 生成合法且不重复的 sheet 名。非法字符替换成下划线，超长截断，重名时追加序号。
         */
        private String uniqueName(String base, String suffix) {
            String cleaned = base == null ? "" : base.replaceAll("[\\\\/?*\\[\\]:]", "_").trim();
            if (cleaned.isEmpty()) {
                cleaned = "Sheet";
            }
            String tail = suffix == null ? "" : suffix;
            String candidate = fit(cleaned, tail);
            int duplicate = 2;
            while (usedNames.contains(candidate.toLowerCase(Locale.ROOT))) {
                candidate = fit(cleaned, tail + "_" + duplicate);
                duplicate++;
            }
            usedNames.add(candidate.toLowerCase(Locale.ROOT));
            return candidate;
        }

        private static String fit(String base, String tail) {
            int room = MAX_SHEET_NAME_LENGTH - tail.length();
            String head = base.length() > room ? base.substring(0, Math.max(room, 0)) : base;
            return head + tail;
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
    private static long countOf(ExportSheet<?, ?> sheet, Object query) {
        return ((ExportSheet) sheet).count(query);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<?> pageOf(ExportSheet<?, ?> sheet, Object query, int pageNo, int pageSize) {
        return ((ExportSheet) sheet).fetchPage(query, pageNo, pageSize);
    }

    private static String errorCode(Exception ex) {
        String message = ex.getMessage() == null ? "" : ex.getMessage();
        if (message.contains("行数与总数不一致")) {
            return "EXPORT_ROW_COUNT_MISMATCH";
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
