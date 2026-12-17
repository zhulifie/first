package com.example.excelexport.domain.export;

import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.infrastructure.task.InMemoryExportTaskRepository;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * 用内存里的“明细”模拟数据库分组：处理器的 count / fetchPage 按分组后的部门计算，
 * 和 SQL 的 {@code SELECT COUNT(*) FROM (SELECT department ... GROUP BY department) t} 以及
 * {@code GROUP BY department ORDER BY department LIMIT offset, pageSize} 语义一致。
 */
public class StatisticsReportExcelExporterTest {

    /** 13 条明细，落在 5 个部门。 */
    private static final List<String> DETAIL_DEPARTMENTS = Arrays.asList(
            "研发部", "产品部", "研发部", "市场部", "人事部", "产品部", "运营部",
            "研发部", "市场部", "运营部", "人事部", "产品部", "研发部");

    @Test
    public void countIsGroupedRowsAndPagesHaveNoDuplicatesOrGaps() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("department-statistics-report");
        repository.save(task);
        GroupedHandler handler = new GroupedHandler(DETAIL_DEPARTMENTS);
        RecordingWriter writer = new RecordingWriter();

        StatisticsReportExcelExporter exporter = new StatisticsReportExcelExporter(
                new NoopStorage(), new SingleWriterFactory(writer), repository);
        exporter.execute(task.snapshot().getTaskId(), handler, "q", 2);

        // 分组后 5 行（部门），不是 13 条明细。每页 2 行 -> 总页数 3。
        assertEquals(5L, handler.lastCount);
        assertEquals(Arrays.asList(1, 2, 3), handler.pageNumbers);
        assertEquals(Arrays.asList(2, 2, 1), writer.batchSizes);

        List<String> exported = writer.rows;
        assertEquals(5, exported.size());
        Set<String> distinct = new LinkedHashSet<String>(exported);
        assertEquals(exported.size(), distinct.size(), "分页结果有重复: " + exported);
        assertEquals(new LinkedHashSet<String>(handler.groupedDepartments()), distinct, "分页结果有遗漏");
        assertEquals(handler.groupedDepartments(), exported, "分组结果应按部门排序");

        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
        assertEquals(100, task.snapshot().getProgressPercent());
    }

    @Test
    public void emptyReportStillWritesHeader() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("department-statistics-report");
        repository.save(task);
        GroupedHandler handler = new GroupedHandler(Collections.<String>emptyList());
        RecordingWriter writer = new RecordingWriter();

        StatisticsReportExcelExporter exporter = new StatisticsReportExcelExporter(
                new NoopStorage(), new SingleWriterFactory(writer), repository);
        exporter.execute(task.snapshot().getTaskId(), handler, "q", 2);

        assertEquals(0L, handler.lastCount);
        assertEquals(Collections.<Integer>emptyList(), handler.pageNumbers);
        assertEquals(Collections.singletonList(0), writer.batchSizes);
        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
    }


    @Test
    public void rowCountMismatchMarksFailed() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("department-statistics-report");
        repository.save(task);
        GroupedHandler handler = new GroupedHandler(DETAIL_DEPARTMENTS) {
            @Override
            public List<String> fetchPage(String query, int pageNo, int pageSize) {
                return pageNo == 1 ? super.fetchPage(query, pageNo, pageSize)
                        : Collections.<String>emptyList();
            }
        };
        StatisticsReportExcelExporter exporter = new StatisticsReportExcelExporter(
                new NoopStorage(), new SingleWriterFactory(new RecordingWriter()), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "q", 2);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertEquals("EXPORT_ROW_COUNT_MISMATCH", task.snapshot().getErrorCode());
    }

    private static class GroupedHandler implements StatisticsReportExportHandler<String, String> {
        private final List<String> details;
        private long lastCount = -1L;
        private final List<Integer> pageNumbers = new ArrayList<Integer>();

        private GroupedHandler(List<String> details) {
            this.details = details;
        }

        private List<String> groupedDepartments() {
            Set<String> set = new java.util.TreeSet<String>(details);
            return new ArrayList<String>(set);
        }

        @Override
        public String code() {
            return "department-statistics-report";
        }

        @Override
        public Class<String> queryType() {
            return String.class;
        }

        @Override
        public Class<String> rowType() {
            return String.class;
        }

        @Override
        public String sheetName() {
            return "部门统计";
        }

        @Override
        public String fileNamePrefix() {
            return "department-statistics-report";
        }

        @Override
        public long count(String query) {
            lastCount = groupedDepartments().size();
            return lastCount;
        }

        @Override
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            pageNumbers.add(pageNo);
            List<String> grouped = groupedDepartments();
            Map<String, Integer> counts = new LinkedHashMap<String, Integer>();
            for (String department : details) {
                Integer c = counts.get(department);
                counts.put(department, c == null ? 1 : c + 1);
            }
            int from = (pageNo - 1) * pageSize;
            List<String> page = new ArrayList<String>();
            for (int i = from; i < Math.min(grouped.size(), from + pageSize); i++) {
                page.add(grouped.get(i));
            }
            return page;
        }
    }

    private static final class RecordingWriter implements ExcelDocumentWriter {
        private final List<Integer> batchSizes = new ArrayList<Integer>();
        private final List<String> rows = new ArrayList<String>();

        @Override
        public void write(List<?> batch) {
            batchSizes.add(batch == null ? 0 : batch.size());
            if (batch != null) {
                for (Object row : batch) {
                    rows.add(String.valueOf(row));
                }
            }
        }

        @Override
        public void close() {
        }
    }

    private static final class SingleWriterFactory implements ExcelDocumentWriterFactory {
        private final ExcelDocumentWriter writer;

        private SingleWriterFactory(ExcelDocumentWriter writer) {
            this.writer = writer;
        }

        @Override
        public ExcelDocumentWriter open(Path file, Class<?> rowType, String sheetName) {
            return writer;
        }
    }

    private static final class NoopStorage implements FileStorage {
        @Override
        public Path allocate(String fileName) {
            return Paths.get(fileName);
        }

        @Override
        public String complete(Path writtenFile) {
            return "/data/" + writtenFile.getFileName();
        }

        @Override
        public Path resolve(String storagePath) {
            return Paths.get(storagePath);
        }

        @Override
        public void deleteQuietly(Path file) {
        }
    }
}
