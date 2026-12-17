package com.example.excelexport.application.listener;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportDefinitionRegistry;
import com.example.excelexport.application.export.ExportHandlerRegistry;
import com.example.excelexport.domain.export.ExcelDocumentWriter;
import com.example.excelexport.domain.export.ExcelDocumentWriterFactory;
import com.example.excelexport.domain.export.ExportSheet;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbook;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbookFactory;
import com.example.excelexport.domain.export.MultiSheetExportDefinition;
import com.example.excelexport.domain.export.MultiSheetStreamingExcelExporter;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.export.StatisticsReportExcelExporter;
import com.example.excelexport.domain.export.StatisticsReportExportHandler;
import com.example.excelexport.domain.export.StreamingExcelExporter;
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

/**
 * 监听器按导出编码所属场景，分发到三个公共导出方法之一。
 */
public class ExportRequestedListenerDispatchTest {

    @Test
    public void dispatchesEachCodeToItsOwnExporter() {
        InMemoryExportTaskRepository tasks = new InMemoryExportTaskRepository();
        Storage storage = new Storage();

        PagedExportHandler<String, String> single = new SingleHandler();
        MultiSheetExportDefinition<String> multi = new MultiDefinition();
        StatisticsReportExportHandler<String, String> stats = new StatsHandler();

        ExportHandlerRegistry singleRegistry = new ExportHandlerRegistry(
                Collections.<PagedExportHandler<?, ?>>singletonList(single));
        ExportDefinitionRegistry definitions = new ExportDefinitionRegistry(
                singleRegistry,
                Collections.<PagedExportHandler<?, ?>>singletonList(single),
                Collections.<MultiSheetExportDefinition<?>>singletonList(multi),
                Collections.<StatisticsReportExportHandler<?, ?>>singletonList(stats));

        SingleWriterFactory singleWriter = new SingleWriterFactory();
        MultiWorkbookFactory multiWorkbook = new MultiWorkbookFactory();

        ExportRequestedListener listener = new ExportRequestedListener(
                definitions,
                singleRegistry,
                new StreamingExcelExporter(storage, singleWriter, tasks),
                new MultiSheetStreamingExcelExporter(storage, multiWorkbook, tasks, 1_048_575),
                new StatisticsReportExcelExporter(storage, singleWriter, tasks),
                tasks,
                100);

        assertEquals(ExportTaskStatus.SUCCESS, run(listener, tasks, "single"));
        assertEquals(Collections.singletonList("single-sheet"), singleWriter.openedSheets);
        assertEquals(0, multiWorkbook.opened);

        assertEquals(ExportTaskStatus.SUCCESS, run(listener, tasks, "multi"));
        assertEquals(1, multiWorkbook.opened);
        assertEquals(Arrays.asList("0:甲", "1:乙"), multiWorkbook.started);
        assertEquals(Collections.singletonList("single-sheet"), singleWriter.openedSheets);

        assertEquals(ExportTaskStatus.SUCCESS, run(listener, tasks, "stats"));
        assertEquals(Arrays.asList("single-sheet", "部门统计"), singleWriter.openedSheets);
        assertEquals(1, multiWorkbook.opened);
    }

    private static ExportTaskStatus run(ExportRequestedListener listener, InMemoryExportTaskRepository tasks, String code) {
        ExportTask task = ExportTask.queued(code);
        tasks.save(task);
        listener.onExportRequested(new ExportRequestedEvent(listener, task.snapshot().getTaskId(), code, "q"));
        return task.snapshot().getStatus();
    }

    private static List<String> rows(String value) {
        return new ArrayList<String>(Collections.singletonList(value));
    }

    private static final class SingleHandler implements PagedExportHandler<String, String> {
        public String code() { return "single"; }
        public Class<String> queryType() { return String.class; }
        public Class<String> rowType() { return String.class; }
        public String sheetName() { return "single-sheet"; }
        public String fileNamePrefix() { return "single"; }
        public long count(String query) { return 1L; }
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            return pageNo == 1 ? rows("s") : Collections.<String>emptyList();
        }
    }

    private static final class Sheet implements ExportSheet<String, String> {
        private final String name;
        private Sheet(String name) { this.name = name; }
        public String sheetName() { return name; }
        public Class<String> rowType() { return String.class; }
        public long count(String query) { return 1L; }
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            return pageNo == 1 ? rows(name) : Collections.<String>emptyList();
        }
    }

    private static final class MultiDefinition implements MultiSheetExportDefinition<String> {
        public String code() { return "multi"; }
        public Class<String> queryType() { return String.class; }
        public String fileNamePrefix() { return "multi"; }
        public List<? extends ExportSheet<String, ?>> sheets() {
            return Arrays.<ExportSheet<String, ?>>asList(new Sheet("甲"), new Sheet("乙"));
        }
    }

    private static final class StatsHandler implements StatisticsReportExportHandler<String, String> {
        public String code() { return "stats"; }
        public Class<String> queryType() { return String.class; }
        public Class<String> rowType() { return String.class; }
        public String sheetName() { return "部门统计"; }
        public String fileNamePrefix() { return "stats"; }
        public long count(String query) { return 1L; }
        public List<String> fetchPage(String query, int pageNo, int pageSize) {
            return pageNo == 1 ? rows("g") : Collections.<String>emptyList();
        }
    }

    private static final class SingleWriterFactory implements ExcelDocumentWriterFactory {
        private final List<String> openedSheets = new ArrayList<String>();

        public ExcelDocumentWriter open(Path file, Class<?> rowType, String sheetName) {
            openedSheets.add(sheetName);
            return new ExcelDocumentWriter() {
                public void write(List<?> rows) { }
                public void close() { }
            };
        }
    }

    private static final class MultiWorkbookFactory implements MultiSheetExcelWorkbookFactory {
        private int opened;
        private final List<String> started = new ArrayList<String>();

        public MultiSheetExcelWorkbook open(Path file) {
            opened++;
            return new MultiSheetExcelWorkbook() {
                public void startSheet(int sheetNo, String sheetName, Class<?> rowType) {
                    started.add(sheetNo + ":" + sheetName);
                }
                public void write(List<?> rows) { }
                public void close() { }
            };
        }
    }

    private static final class Storage implements FileStorage {
        public Path allocate(String fileName) { return Paths.get(fileName); }
        public String complete(Path writtenFile) { return "/data/" + writtenFile.getFileName(); }
        public Path resolve(String storagePath) { return Paths.get(storagePath); }
        public void deleteQuietly(Path file) { }
    }
}
