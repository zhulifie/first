package com.example.excelexport.infrastructure.persistence;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import com.example.excelexport.domain.task.ExportTask;
import com.example.excelexport.domain.task.ExportTaskStatus;
import com.example.excelexport.infrastructure.persistence.dataobject.ExportTaskDO;
import com.example.excelexport.infrastructure.persistence.mapper.ExportTaskMapper;
import com.example.excelexport.infrastructure.persistence.repository.DbExportTaskRepository;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 用 Mockito mock 出一个“内存版 export_task 表”：insert/selectById/selectOne 维护一个 Map，
 * CAS 方法按与 Mapper SQL 相同的前置状态条件模拟并返回更新行数。
 * 这样验证的是仓储层真实的 CAS 语义（谁能抢占、谁不能覆盖），而不是只验证 mock 被调用过。
 */
public class DbExportTaskRepositoryTest {

    private static final Long OWNER_ID = 1001L;
    private static final Long OTHER_OWNER_ID = 2002L;
    private static final LocalDateTime CREATED = LocalDateTime.of(2026, 12, 17, 8, 0, 0);

    private Map<String, ExportTaskDO> table;
    private DbExportTaskRepository repository;

    @BeforeAll
    public static void initTableInfo() {
        // 没有 Spring/MyBatis 环境时，LambdaQueryWrapper 解析方法引用需要先初始化 TableInfo。
        TableInfoHelper.initTableInfo(
                new MapperBuilderAssistant(new MybatisConfiguration(), ""), ExportTaskDO.class);
    }

    @BeforeEach
    public void setUp() {
        table = new HashMap<String, ExportTaskDO>();
        ExportTaskMapper mapper = mock(ExportTaskMapper.class);

        when(mapper.insert(any(ExportTaskDO.class))).thenAnswer(invocation -> {
            ExportTaskDO row = invocation.getArgument(0);
            table.put(row.getId(), row);
            return 1;
        });
        when(mapper.selectById(anyString())).thenAnswer(invocation -> table.get(invocation.getArgument(0)));
        when(mapper.selectOne(any(LambdaQueryWrapper.class))).thenAnswer(invocation -> {
            // findByIdAndOwner 依次 eq(id)、eq(ownerId)，参数按 MPGENVAL1、MPGENVAL2 的顺序生成。
            LambdaQueryWrapper<?> wrapper = invocation.getArgument(0);
            // 参数在生成 SQL 片段时才填充，先触发一次。
            wrapper.getSqlSegment();
            Map<String, Object> params = wrapper.getParamNameValuePairs();
            List<String> keys = new ArrayList<String>(params.keySet());
            Collections.sort(keys, new Comparator<String>() {
                @Override
                public int compare(String left, String right) {
                    int byLength = left.length() - right.length();
                    return byLength != 0 ? byLength : left.compareTo(right);
                }
            });
            String id = (String) params.get(keys.get(0));
            Long ownerId = (Long) params.get(keys.get(1));
            ExportTaskDO row = table.get(id);
            return row != null && ownerId != null && ownerId.equals(row.getOwnerId()) ? row : null;
        });

        // 以下四个 answer 与 ExportTaskMapper 的 SQL 条件一一对应。
        when(mapper.tryMarkRunning(anyString())).thenAnswer(invocation -> {
            ExportTaskDO row = table.get(invocation.getArgument(0));
            if (row == null || !"QUEUED".equals(row.getStatus())) {
                return 0;
            }
            row.setStatus("RUNNING");
            row.setUpdatedTime(LocalDateTime.now());
            row.setVersion(versionOf(row) + 1);
            return 1;
        });
        when(mapper.updateProgress(anyString(), anyInt())).thenAnswer(invocation -> {
            ExportTaskDO row = table.get(invocation.getArgument(0));
            int percent = invocation.getArgument(1);
            if (row == null || !"RUNNING".equals(row.getStatus())) {
                return 0;
            }
            int current = row.getProgressPercent() == null ? 0 : row.getProgressPercent().intValue();
            row.setProgressPercent(Math.max(current, percent));
            row.setUpdatedTime(LocalDateTime.now());
            row.setVersion(versionOf(row) + 1);
            return 1;
        });
        when(mapper.trySucceed(anyString(), anyString(), anyString(), any(Long.class))).thenAnswer(invocation -> {
            ExportTaskDO row = table.get(invocation.getArgument(0));
            if (row == null || !"RUNNING".equals(row.getStatus())) {
                return 0;
            }
            row.setStatus("SUCCESS");
            row.setProgressPercent(100);
            row.setFilePath(invocation.getArgument(1));
            row.setFileName(invocation.getArgument(2));
            row.setFileSize(invocation.getArgument(3));
            row.setErrorCode(null);
            row.setErrorMessage(null);
            row.setFinishedTime(LocalDateTime.now());
            row.setUpdatedTime(LocalDateTime.now());
            row.setVersion(versionOf(row) + 1);
            return 1;
        });
        when(mapper.tryFail(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            ExportTaskDO row = table.get(invocation.getArgument(0));
            if (row == null || !("QUEUED".equals(row.getStatus()) || "RUNNING".equals(row.getStatus()))) {
                return 0;
            }
            row.setStatus("FAILED");
            row.setErrorCode(invocation.getArgument(1));
            row.setErrorMessage(invocation.getArgument(2));
            row.setFinishedTime(LocalDateTime.now());
            row.setUpdatedTime(LocalDateTime.now());
            row.setVersion(versionOf(row) + 1);
            return 1;
        });

        when(mapper.tryFailFromQueued(anyString(), anyString(), anyString())).thenAnswer(invocation -> {
            ExportTaskDO row = table.get(invocation.getArgument(0));
            if (row == null || !"QUEUED".equals(row.getStatus())) {
                return 0;
            }
            row.setStatus("FAILED");
            row.setErrorCode(invocation.getArgument(1));
            row.setErrorMessage(invocation.getArgument(2));
            row.setFinishedTime(LocalDateTime.now());
            row.setUpdatedTime(LocalDateTime.now());
            row.setVersion(versionOf(row) + 1);
            return 1;
        });

        repository = new DbExportTaskRepository(mapper);
    }

    @Test
    public void saveThenFindByIdReturnsAllFields() {
        repository.save(queuedTask("task-1", OWNER_ID));

        Optional<ExportTask> found = repository.findById("task-1");
        assertTrue(found.isPresent());
        ExportTask.Snapshot snapshot = found.get().snapshot();
        assertEquals("task-1", snapshot.getTaskId());
        assertEquals(OWNER_ID, snapshot.getOwnerId());
        assertEquals("employee-export", snapshot.getExportCode());
        assertEquals("EMPLOYEE", snapshot.getScene());
        assertEquals(ExportTaskStatus.QUEUED, snapshot.getStatus());
        assertEquals(0, snapshot.getProgressPercent());
        assertNull(snapshot.getFileName());
        assertNull(snapshot.getFilePath());
        assertNull(snapshot.getFileSize());
        assertNull(snapshot.getErrorCode());
        assertNull(snapshot.getErrorMessage());
        assertEquals("{\"department\":\"研发部\"}", snapshot.getQueryParams());
        assertEquals(CREATED, snapshot.getCreatedTime());
        assertEquals(CREATED, snapshot.getUpdatedTime());
        assertNull(snapshot.getFinishedTime());
        assertEquals(0, snapshot.getVersion());

        assertFalse(repository.findById("no-such-task").isPresent());
    }

    @Test
    public void findByIdAndOwnerHidesOtherPeoplesTasks() {
        repository.save(queuedTask("task-2", OWNER_ID));

        assertTrue(repository.findByIdAndOwner("task-2", OWNER_ID).isPresent());
        assertFalse(repository.findByIdAndOwner("task-2", OTHER_OWNER_ID).isPresent());
        assertFalse(repository.findByIdAndOwner("no-such-task", OWNER_ID).isPresent());
    }

    @Test
    public void tryMarkRunningOnlySucceedsOnce() {
        repository.save(queuedTask("task-3", OWNER_ID));

        assertTrue(repository.tryMarkRunning("task-3"));
        // 重复投递的事件第二次抢占必须失败，避免同一任务被执行两次。
        assertFalse(repository.tryMarkRunning("task-3"));
        assertFalse(repository.tryMarkRunning("no-such-task"));

        ExportTask.Snapshot snapshot = repository.findById("task-3").get().snapshot();
        assertEquals(ExportTaskStatus.RUNNING, snapshot.getStatus());
        assertEquals(1, snapshot.getVersion());
    }

    @Test
    public void trySucceedOnlyFromRunning() {
        repository.save(queuedTask("task-4", OWNER_ID));

        assertFalse(repository.trySucceed("task-4", "/tmp/a.xlsx", "a.xlsx", 1024L));
        assertEquals(ExportTaskStatus.QUEUED,
                repository.findById("task-4").get().snapshot().getStatus());

        assertTrue(repository.tryMarkRunning("task-4"));
        assertTrue(repository.trySucceed("task-4", "/tmp/a.xlsx", "a.xlsx", 1024L));

        ExportTask.Snapshot snapshot = repository.findById("task-4").get().snapshot();
        assertEquals(ExportTaskStatus.SUCCESS, snapshot.getStatus());
        assertEquals(100, snapshot.getProgressPercent());
        assertEquals("/tmp/a.xlsx", snapshot.getFilePath());
        assertEquals("a.xlsx", snapshot.getFileName());
        assertEquals(Long.valueOf(1024L), snapshot.getFileSize());
        assertNull(snapshot.getErrorCode());
        assertNull(snapshot.getErrorMessage());
        assertTrue(snapshot.getFinishedTime() != null);

        // 已成功后不能再次成功，也不能被重新拉起执行。
        assertFalse(repository.trySucceed("task-4", "/tmp/b.xlsx", "b.xlsx", 2048L));
        assertFalse(repository.tryMarkRunning("task-4"));
        assertEquals("/tmp/a.xlsx", repository.findById("task-4").get().snapshot().getFilePath());
    }

    @Test
    public void tryFailCannotOverwriteSuccess() {
        repository.save(queuedTask("task-5", OWNER_ID));
        assertTrue(repository.tryMarkRunning("task-5"));
        assertTrue(repository.trySucceed("task-5", "/tmp/a.xlsx", "a.xlsx", 1024L));

        // 迟到的失败回调不能覆盖已成功的结果。
        assertFalse(repository.tryFail("task-5", "EXPORT_FAILED", "迟到的失败"));

        ExportTask.Snapshot snapshot = repository.findById("task-5").get().snapshot();
        assertEquals(ExportTaskStatus.SUCCESS, snapshot.getStatus());
        assertNull(snapshot.getErrorCode());
        assertNull(snapshot.getErrorMessage());
    }

    @Test
    public void tryFailFromQueuedNormalizesError() {
        repository.save(queuedTask("task-6", OWNER_ID));

        assertTrue(repository.tryFail("task-6", null, "第一行\n第二行\r\n第三行"));
        ExportTask.Snapshot snapshot = repository.findById("task-6").get().snapshot();
        assertEquals(ExportTaskStatus.FAILED, snapshot.getStatus());
        assertEquals("EXPORT_FAILED", snapshot.getErrorCode());
        assertEquals("第一行 第二行  第三行", snapshot.getErrorMessage());
        assertTrue(snapshot.getFinishedTime() != null);

        // 已失败后不能再失败/成功。
        assertFalse(repository.tryFail("task-6", "OTHER", "再次失败"));
        assertFalse(repository.trySucceed("task-6", "/tmp/a.xlsx", "a.xlsx", 1L));
    }

    @Test
    public void updateProgressOnlyIncreasesAndCapsAt99() {
        repository.save(queuedTask("task-7", OWNER_ID));

        // 还没开始执行时进度更新应被忽略。
        repository.updateProgress("task-7", 50);
        assertEquals(0, progressOf("task-7"));

        assertTrue(repository.tryMarkRunning("task-7"));
        repository.updateProgress("task-7", 50);
        assertEquals(50, progressOf("task-7"));

        // 只增不减：迟到的旧进度不能把进度打回去。
        repository.updateProgress("task-7", 30);
        assertEquals(50, progressOf("task-7"));

        // 封顶 99，100 只由成功写入；负数钳到 0 后同样不会倒退。
        repository.updateProgress("task-7", 150);
        assertEquals(99, progressOf("task-7"));
        repository.updateProgress("task-7", -5);
        assertEquals(99, progressOf("task-7"));

        assertTrue(repository.trySucceed("task-7", "/tmp/a.xlsx", "a.xlsx", 1024L));
        assertEquals(100, progressOf("task-7"));
        repository.updateProgress("task-7", 10);
        assertEquals(100, progressOf("task-7"));
    }

    @Test
    public void trySucceedRejectsBlankPathAndTryFailFromQueuedSkipsRunning() {
        repository.save(queuedTask("task-8", OWNER_ID));
        assertTrue(repository.tryMarkRunning("task-8"));

        // 生产实现与领域契约一致：禁止 succeed(null)
        assertThrows(IllegalArgumentException.class,
                () -> repository.trySucceed("task-8", null, null, null));
        assertThrows(IllegalArgumentException.class,
                () -> repository.trySucceed("task-8", "  ", "a.xlsx", 1L));
        assertEquals(ExportTaskStatus.RUNNING,
                repository.findById("task-8").get().snapshot().getStatus());

        // 监听器兜底只动 QUEUED，RUNNING 归执行者收尾
        assertFalse(repository.tryFailFromQueued("task-8", "EXPORT_FAILED", "duplicate event"));
        assertEquals(ExportTaskStatus.RUNNING,
                repository.findById("task-8").get().snapshot().getStatus());

        repository.save(queuedTask("task-9", OWNER_ID));
        assertTrue(repository.tryFailFromQueued("task-9", "EXPORT_FAILED", "dispatch failed"));
        assertEquals(ExportTaskStatus.FAILED,
                repository.findById("task-9").get().snapshot().getStatus());
    }

    private int progressOf(String taskId) {
        return repository.findById(taskId).get().snapshot().getProgressPercent();
    }

    private static int versionOf(ExportTaskDO row) {
        return row.getVersion() == null ? 0 : row.getVersion().intValue();
    }

    private static ExportTask queuedTask(String taskId, Long ownerId) {
        return ExportTask.restore(
                taskId,
                ownerId,
                "employee-export",
                "EMPLOYEE",
                ExportTaskStatus.QUEUED,
                0,
                null,
                null,
                null,
                null,
                null,
                "{\"department\":\"研发部\"}",
                CREATED,
                CREATED,
                null,
                0);
    }
}
