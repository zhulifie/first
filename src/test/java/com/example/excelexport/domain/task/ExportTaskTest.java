package com.example.excelexport.domain.task;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class ExportTaskTest {

    @Test
    public void onlyLegalTransitionsAreAllowed() {
        ExportTask task = ExportTask.queued(1L, "demo", "SINGLE_SHEET", null);
        // QUEUED 不能直接成功
        assertFalse(task.trySucceed("/data/a.xlsx", "a.xlsx", 10L));
        assertEquals(ExportTaskStatus.QUEUED, task.snapshot().getStatus());

        assertTrue(task.tryMarkRunning());
        // 重复抢占失败
        assertFalse(task.tryMarkRunning());

        assertTrue(task.trySucceed("/data/a.xlsx", "a.xlsx", 10L));
        assertEquals(100, task.snapshot().getProgressPercent());
        // 终态不能再改
        assertFalse(task.tryFail("EXPORT_FAILED", "late failure"));
        assertFalse(task.trySucceed("/data/b.xlsx", "b.xlsx", 10L));
        assertEquals("/data/a.xlsx", task.snapshot().getFilePath());
    }

    @Test
    public void failedIsTerminalAndQueuedCanFail() {
        ExportTask task = ExportTask.queued("demo");
        assertTrue(task.tryFail("EXPORT_REJECTED", "pool full"));
        assertFalse(task.tryMarkRunning());
        assertFalse(task.trySucceed("/data/a.xlsx", "a.xlsx", 1L));
        assertEquals(ExportTaskStatus.FAILED, task.snapshot().getStatus());
    }

    @Test
    public void succeedWithBlankPathIsRejected() {
        ExportTask task = ExportTask.queued("demo");
        assertTrue(task.tryMarkRunning());
        assertThrows(IllegalArgumentException.class, () -> task.trySucceed(null, null, null));
        assertThrows(IllegalArgumentException.class, () -> task.succeed("  "));
        assertEquals(ExportTaskStatus.RUNNING, task.snapshot().getStatus());
    }

    @Test
    public void tryFailFromQueuedDoesNotTouchRunningTask() {
        ExportTask task = ExportTask.queued("demo");
        assertTrue(task.tryMarkRunning());
        // 重复事件的兜底不能把运行中任务打成失败
        assertFalse(task.tryFailFromQueued("EXPORT_FAILED", "duplicate event"));
        assertEquals(ExportTaskStatus.RUNNING, task.snapshot().getStatus());

        ExportTask queued = ExportTask.queued("demo");
        assertTrue(queued.tryFailFromQueued("EXPORT_FAILED", "dispatch failed"));
        assertEquals(ExportTaskStatus.FAILED, queued.snapshot().getStatus());
    }

    @Test
    public void progressCapsAt99UntilSuccess() {
        ExportTask task = ExportTask.queued("demo");
        task.updateProgress(50);
        assertEquals(0, task.snapshot().getProgressPercent());
        assertTrue(task.tryMarkRunning());
        task.updateProgress(100);
        assertEquals(99, task.snapshot().getProgressPercent());
        task.updateProgress(10);
        assertEquals(99, task.snapshot().getProgressPercent());
    }
}
