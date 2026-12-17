package com.example.excelexport.application.service;

import com.example.excelexport.application.event.ExportRequestedEvent;
import com.example.excelexport.application.export.ExportDefinitionRegistry;
import com.example.excelexport.application.export.ExportHandlerRegistry;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportNotReadyException;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskNotFoundException;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.infrastructure.storage.LocalFileStorage;
import com.example.excelexport.infrastructure.task.InMemoryExportTaskRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ApplicationEvent;
import org.springframework.context.ApplicationEventPublisher;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ExportApplicationServiceTest {

    @TempDir
    Path tempDir;

    @Test
    public void submitOnlyPublishesEventAndLeavesTaskQueued() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        RecordingPublisher publisher = new RecordingPublisher();
        ExportApplicationService service = service(repository, publisher, new LocalFileStorage(tempDir.toString()));

        ExportTask task = service.submit(1L, StubHandler.CODE, EmployeeExportQuery.empty());

        assertEquals(ExportTaskStatus.QUEUED, task.snapshot().getStatus());
        assertEquals(0, task.snapshot().getProgressPercent());
        assertEquals(1, publisher.events.size());
        ExportRequestedEvent event = publisher.events.get(0);
        assertEquals(task.snapshot().getTaskId(), event.getTaskId());
        assertEquals(StubHandler.CODE, event.getExportCode());
        assertTrue(event.getQuery() instanceof EmployeeExportQuery);
        assertEquals(ExportTaskStatus.QUEUED, repository.findById(task.snapshot().getTaskId()).get().snapshot().getStatus());
    }

    @Test
    public void rejectedAsyncSubmissionMarksTaskFailed() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ApplicationEventPublisher publisher = new ApplicationEventPublisher() {
            @Override
            public void publishEvent(ApplicationEvent event) {
                throw new RejectedExecutionException("pool full");
            }

            @Override
            public void publishEvent(Object event) {
                throw new RejectedExecutionException("pool full");
            }
        };
        ExportApplicationService service = service(repository, publisher, new LocalFileStorage(tempDir.toString()));

        ExportTask task = service.submit(1L, StubHandler.CODE, EmployeeExportQuery.empty());

        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
        assertTrue(task.snapshot().getErrorMessage().contains("线程池已满"));
    }

    @Test
    public void downloadRequiresSuccessAndKeepsFile(@TempDir Path dir) throws Exception {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        LocalFileStorage storage = new LocalFileStorage(dir.toString());
        ExportApplicationService service = service(repository, new RecordingPublisher(), storage);
        ExportTask task = ExportTask.queued(1L, StubHandler.CODE, "SINGLE_SHEET", null);
        repository.save(task);
        task.markRunning();
        Path file = storage.allocate("company-employee-test.xlsx");
        Files.write(file, "excel".getBytes(StandardCharsets.UTF_8));
        task.succeed(storage.complete(file));

        Path downloaded = service.requireDownloadableFile(task.snapshot().getTaskId(), 1L);

        assertEquals(file.toAbsolutePath().normalize(), downloaded);
        assertTrue(Files.exists(downloaded));
    }

    @Test
    public void downloadBeforeSuccessIsRejected() {
        InMemoryExportTaskRepository repository = new InMemoryExportTaskRepository();
        ExportApplicationService service = service(repository, new RecordingPublisher(), new LocalFileStorage(tempDir.toString()));
        ExportTask task = ExportTask.queued(1L, StubHandler.CODE, "SINGLE_SHEET", null);
        repository.save(task);

        assertThrows(ExportNotReadyException.class,
                () -> service.requireDownloadableFile(task.snapshot().getTaskId(), 1L));
        assertThrows(ExportTaskNotFoundException.class, () -> service.requireTask("missing", 1L));
        // 别人的任务统一按不存在处理
        assertThrows(ExportTaskNotFoundException.class,
                () -> service.requireTask(task.snapshot().getTaskId(), 2L));
        assertThrows(ExportTaskNotFoundException.class,
                () -> service.requireDownloadableFile(task.snapshot().getTaskId(), 2L));
    }

    private static ExportApplicationService service(InMemoryExportTaskRepository repository,
                                                    ApplicationEventPublisher publisher,
                                                    LocalFileStorage storage) {
        ExportHandlerRegistry registry = new ExportHandlerRegistry(
                Collections.<PagedExportHandler<?, ?>>singletonList(new StubHandler()));
        ExportDefinitionRegistry definitions = new ExportDefinitionRegistry(
                registry,
                Collections.<PagedExportHandler<?, ?>>singletonList(new StubHandler()),
                null,
                null);
        return new ExportApplicationService(repository, definitions, publisher, storage);
    }

    private static final class RecordingPublisher implements ApplicationEventPublisher {
        private final List<ExportRequestedEvent> events = new ArrayList<ExportRequestedEvent>();

        @Override
        public void publishEvent(ApplicationEvent event) {
            events.add((ExportRequestedEvent) event);
        }

        @Override
        public void publishEvent(Object event) {
            events.add((ExportRequestedEvent) event);
        }
    }

    private static final class StubHandler implements PagedExportHandler<EmployeeExportQuery, String> {
        private static final String CODE = "company-employee";

        @Override
        public String code() {
            return CODE;
        }

        @Override
        public Class<EmployeeExportQuery> queryType() {
            return EmployeeExportQuery.class;
        }

        @Override
        public Class<String> rowType() {
            return String.class;
        }

        @Override
        public String sheetName() {
            return "员工";
        }

        @Override
        public String fileNamePrefix() {
            return "company-employee";
        }

        @Override
        public long count(EmployeeExportQuery query) {
            return 0L;
        }

        @Override
        public List<String> fetchPage(EmployeeExportQuery query, int pageNo, int pageSize) {
            return Collections.emptyList();
        }
    }
}
