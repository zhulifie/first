package com.example.excelexport.domain.export;

import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.infrastructure.task.InMemoryExportTaskRepository;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class StreamingExcelExporterTest {

    @Test
    public void writesOnePageAtATimeAndUpdatesProgress() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 25);
        RecordingWriter writer = new RecordingWriter();
        RecordingStorage storage = new RecordingStorage();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                storage, new SingleWriterFactory(writer), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);

        assertEquals(Collections.singletonList(25), handler.counts);
        assertEquals(intList(1, 2, 3), handler.pageNumbers);
        assertEquals(intList(10, 10, 10), handler.pageSizes);
        assertEquals(intList(0, 40, 80), handler.progressAtFetch);
        assertEquals(intList(10, 10, 5), writer.batchSizes);
        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
        assertEquals(100, task.snapshot().getProgressPercent());
        assertEquals("/data/demo.xlsx", task.snapshot().getFilePath());
        assertEquals(1, storage.completed);
        assertEquals(0, storage.deleted);
        assertNull(task.snapshot().getErrorMessage());
    }

    @Test
    public void emptyResultStillSucceedsWithoutPaging() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 0);
        RecordingWriter writer = new RecordingWriter();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                new RecordingStorage(), new SingleWriterFactory(writer), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);

        assertTrue(handler.pageNumbers.isEmpty());
        assertEquals(Collections.singletonList(0), writer.batchSizes);
        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
        assertEquals(100, task.snapshot().getProgressPercent());
    }

    @Test
    public void writeFailureMarksTaskFailedAndDeletesFile() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 25);
        RecordingWriter writer = new RecordingWriter();
        writer.failOnBatch = 2;
        RecordingStorage storage = new RecordingStorage();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                storage, new SingleWriterFactory(writer), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertEquals(40, task.snapshot().getProgressPercent());
        assertTrue(task.snapshot().getErrorMessage().contains("第 2 页写入失败"));
        assertEquals(1, storage.deleted);
        assertEquals(0, storage.completed);
    }

    @Test
    public void rejectsMismatchedQueryType() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 3);
        RecordingWriter writer = new RecordingWriter();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                new RecordingStorage(), new SingleWriterFactory(writer), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, Integer.valueOf(1), 10);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertTrue(writer.batchSizes.isEmpty());
        assertTrue(task.snapshot().getErrorMessage().contains("查询参数类型不匹配"));
    }


    @Test
    public void rowCountMismatchMarksFailedAndDeletesFile() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        // count 说 25 行，但第 2 页开始查不到（模拟导出中途数据被删）
        RecordingHandler handler = new RecordingHandler(task, 25) {
            @Override
            public List<String> fetchPage(String query, int pageNo, int pageSize) {
                return pageNo == 1 ? super.fetchPage(query, pageNo, pageSize)
                        : Collections.<String>emptyList();
            }
        };
        RecordingStorage storage = new RecordingStorage();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                storage, new SingleWriterFactory(new RecordingWriter()), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertEquals("EXPORT_ROW_COUNT_MISMATCH", task.snapshot().getErrorCode());
        assertEquals(1, storage.deleted);
        assertEquals(0, storage.completed);
    }

    @Test
    public void duplicateExecuteAfterSuccessIsSkipped() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 5);
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                new RecordingStorage(), new SingleWriterFactory(new RecordingWriter()), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);
        exporter.execute(task.snapshot().getTaskId(), handler, "query", 10);

        assertEquals(ExportTaskStatus.SUCCESS, task.snapshot().getStatus());
        assertEquals(1, handler.counts.size());
    }

    @Test
    public void duplicateExecuteWhileRunningWithBadQueryDoesNotFailTask() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        // 原执行者已抢占
        assertTrue(repository.tryMarkRunning(task.snapshot().getTaskId()));
        RecordingHandler handler = new RecordingHandler(task, 5);
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                new RecordingStorage(), new SingleWriterFactory(new RecordingWriter()), repository);

        // 重复事件带着错误类型的查询参数进来，也不能把 RUNNING 任务打成 FAILED
        exporter.execute(task.snapshot().getTaskId(), handler, Integer.valueOf(1), 10);

        assertEquals(ExportTaskStatus.RUNNING, task.snapshot().getStatus());
        assertTrue(handler.counts.isEmpty());
    }

    @Test
    public void totalAboveXlsxLimitFailsFast() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportTask task = ExportTask.queued("demo");
        repository.save(task);
        RecordingHandler handler = new RecordingHandler(task, 1_048_576);
        RecordingWriter writer = new RecordingWriter();
        StreamingExcelExporter exporter = new StreamingExcelExporter(
                new RecordingStorage(), new SingleWriterFactory(writer), repository);

        exporter.execute(task.snapshot().getTaskId(), handler, "query", 1000);

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertEquals("EXPORT_TOO_LARGE", task.snapshot().getErrorCode());
        assertTrue(writer.batchSizes.isEmpty());
        assertTrue(handler.pageNumbers.isEmpty());
    }

    private static List<Integer> intList(int a, int b, int c) {
        List<Integer> values = new ArrayList<Integer>();
        values.add(a);
        values.add(b);
        values.add(c);
        return values;
    }

    private static class RecordingHandler implements PagedExportHandler<String, String> {
        private final ExportTask task;
        private final int total;
        private final List<Integer> counts = new ArrayList<Integer>();
        private final List<Integer> pageNumbers = new ArrayList<Integer>();
        private final List<Integer> pageSizes = new ArrayList<Integer>();
        private final List<Integer> progressAtFetch = new ArrayList<Integer>();

        private RecordingHandler(ExportTask task, int total) {
            this.task = task;
            this.total = total;
        }

        @Override
        public String code() {
            return "demo";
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
            return "demo";
        }

        @Override
        public String fileNamePrefix() {
            return "demo";
        }

        @Override
        public long count(String query) {
            counts.add(total);
            return total;
        }

        @Override
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            progressAtFetch.add(task.snapshot().getProgressPercent());
            pageNumbers.add(pageNo);
            pageSizes.add(pageSize);
            int from = (pageNo - 1) * pageSize;
            if (from >= total) {
                return Collections.emptyList();
            }
            int size = Math.min(pageSize, total - from);
            List<String> page = new ArrayList<String>(size);
            for (int i = 0; i < size; i++) {
                page.add("row-" + (from + i));
            }
            return page;
        }
    }

    private static final class RecordingWriter implements ExcelDocumentWriter {
        private final List<Integer> batchSizes = new ArrayList<Integer>();
        private int failOnBatch;
        private int writes;

        @Override
        public void write(List<?> rows) {
            writes++;
            if (failOnBatch > 0 && writes == failOnBatch) {
                throw new IllegalStateException("第 " + failOnBatch + " 页写入失败");
            }
            batchSizes.add(rows == null ? 0 : rows.size());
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

    private static final class RecordingStorage implements FileStorage {
        private int completed;
        private int deleted;

        @Override
        public Path allocate(String fileName) {
            return Paths.get(fileName);
        }

        @Override
        public String complete(Path writtenFile) {
            completed++;
            return "/data/demo.xlsx";
        }

        @Override
        public Path resolve(String storagePath) {
            return Paths.get(storagePath);
        }

        @Override
        public void deleteQuietly(Path file) {
            deleted++;
        }
    }
}
