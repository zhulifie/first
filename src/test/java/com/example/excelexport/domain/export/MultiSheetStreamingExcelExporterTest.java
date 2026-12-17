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
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class MultiSheetStreamingExcelExporterTest {

    @Test
    public void writesEachSheetWithItsOwnCountAndPages() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("multi");
        repository.save(task);
        FakeSheet active = new FakeSheet("在职员工", 5, 0);
        FakeSheet departed = new FakeSheet("离职员工", 3, 100);
        RecordingWorkbook workbook = new RecordingWorkbook().withTask(task);

        MultiSheetStreamingExcelExporter exporter = new MultiSheetStreamingExcelExporter(
                new NoopStorage(), new SingleWorkbookFactory(workbook), repository, 1_048_575);
        exporter.execute(task.snapshot().getTaskId(), definition(active, departed), "q", 2);

        // 每个 sheet 各查一次总数，各自从第 1 页翻到自己的总页数：5 条 -> 3 页，3 条 -> 2 页。
        assertEquals(1, active.countCalls);
        assertEquals(1, departed.countCalls);
        assertEquals(Arrays.asList(1, 2, 3), active.pageNumbers);
        assertEquals(Arrays.asList(1, 2), departed.pageNumbers);

        assertEquals(Arrays.asList("0:在职员工", "1:离职员工"), workbook.startedSheets);
        assertEquals(Arrays.asList(
                "在职员工:[A0, A1]",
                "在职员工:[A2, A3]",
                "在职员工:[A4]",
                "离职员工:[D100, D101]",
                "离职员工:[D102]"), workbook.writes);
        // 进度在每页写完之后更新，所以写入时看到的是上一页之后的进度。分母是合计 8 条：0, 2/8=25, 4/8=50, 5/8=62, 7/8=87
        assertEquals(Arrays.asList(0, 25, 50, 62, 87), workbook.progressAtWrite);
        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
        assertEquals(100, task.snapshot().getProgressPercent());
    }

    @Test
    public void splitsOneSheetIntoNextSheetWhenRowLimitIsSmall() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("multi");
        repository.save(task);
        // 每页 4 条，单个 sheet 上限 3 条数据：一页会跨 sheet。
        FakeSheet active = new FakeSheet("在职员工", 7, 0);
        FakeSheet empty = new FakeSheet("离职员工", 0, 0);
        RecordingWorkbook workbook = new RecordingWorkbook();

        MultiSheetStreamingExcelExporter exporter = new MultiSheetStreamingExcelExporter(
                new NoopStorage(), new SingleWorkbookFactory(workbook), repository, 3);
        exporter.execute(task.snapshot().getTaskId(), definition(active, empty), "q", 4);

        assertEquals(Arrays.asList("0:在职员工", "1:在职员工_2", "2:在职员工_3", "3:离职员工"),
                workbook.startedSheets);
        assertEquals(Arrays.asList(
                "在职员工:[A0, A1, A2]",
                "在职员工_2:[A3]",
                "在职员工_2:[A4, A5]",
                "在职员工_3:[A6]",
                "离职员工:[]"), workbook.writes);
        assertTrue(empty.pageNumbers.isEmpty(), "空 sheet 不应该分页查询");
        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
    }

    @Test
    public void rejectsRowLimitAboveXlsxMaximum() {
        try {
            new MultiSheetStreamingExcelExporter(new NoopStorage(), new SingleWorkbookFactory(new RecordingWorkbook()),
                    new InMemoryExportTaskRepository(), 1_048_576);
            throw new AssertionError("应当拒绝超过 xlsx 上限的配置");
        } catch (IllegalArgumentException expected) {
            assertTrue(expected.getMessage().contains("1048575"));
        }
    }


    @Test
    public void sheetRowCountMismatchMarksFailed() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("multi");
        repository.save(task);
        FakeSheet active = new FakeSheet("在职员工", 5, 0) {
            @Override
            public List<String> fetchPage(String query, int pageNo, int pageSize) {
                return pageNo == 1 ? super.fetchPage(query, pageNo, pageSize)
                        : Collections.<String>emptyList();
            }
        };
        MultiSheetStreamingExcelExporter exporter = new MultiSheetStreamingExcelExporter(
                new NoopStorage(), new SingleWorkbookFactory(new RecordingWorkbook()), repository, 1_048_575);

        exporter.execute(task.snapshot().getTaskId(), definition(active), "q", 2);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertEquals("EXPORT_ROW_COUNT_MISMATCH", task.snapshot().getErrorCode());
    }

    private static MultiSheetExportDefinition<String> definition(final ExportSheet<String, ?>... sheets) {
        return new MultiSheetExportDefinition<String>() {
            @Override
            public String code() {
                return "multi";
            }

            @Override
            public Class<String> queryType() {
                return String.class;
            }

            @Override
            public String fileNamePrefix() {
                return "multi";
            }

            @Override
            public List<? extends ExportSheet<String, ?>> sheets() {
                return Arrays.asList(sheets);
            }
        };
    }

    private static class FakeSheet implements ExportSheet<String, String> {
        private final String name;
        private final int total;
        private final int idOffset;
        private final String prefix;
        private int countCalls;
        private final List<Integer> pageNumbers = new ArrayList<Integer>();

        private FakeSheet(String name, int total, int idOffset) {
            this.name = name;
            this.total = total;
            this.idOffset = idOffset;
            this.prefix = name.startsWith("在职") ? "A" : "D";
        }

        @Override
        public String sheetName() {
            return name;
        }

        @Override
        public Class<String> rowType() {
            return String.class;
        }

        @Override
        public long count(String query) {
            countCalls++;
            return total;
        }

        @Override
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            pageNumbers.add(pageNo);
            int from = (pageNo - 1) * pageSize;
            List<String> page = new ArrayList<String>();
            for (int i = from; i < Math.min(total, from + pageSize); i++) {
                page.add(prefix + (idOffset + i));
            }
            return page;
        }
    }

    private static final class RecordingWorkbook implements MultiSheetExcelWorkbook {
        private final List<String> startedSheets = new ArrayList<String>();
        private final List<String> writes = new ArrayList<String>();
        private final List<Integer> progressAtWrite = new ArrayList<Integer>();
        private String current;
        private ExportTask task;

        private RecordingWorkbook withTask(ExportTask task) {
            this.task = task;
            return this;
        }

        @Override
        public void startSheet(int sheetNo, String sheetName, Class<?> rowType) {
            startedSheets.add(sheetNo + ":" + sheetName);
            current = sheetName;
        }

        @Override
        public void write(List<?> rows) {
            writes.add(current + ":" + rows);
            if (task != null && rows != null && !rows.isEmpty()) {
                progressAtWrite.add(task.snapshot().getProgressPercent());
            }
        }

        @Override
        public void close() {
        }
    }

    private static final class SingleWorkbookFactory implements MultiSheetExcelWorkbookFactory {
        private final RecordingWorkbook workbook;

        private SingleWorkbookFactory(RecordingWorkbook workbook) {
            this.workbook = workbook;
        }

        @Override
        public MultiSheetExcelWorkbook open(Path file) {
            return workbook;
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
