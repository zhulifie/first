package com.example.excelexport.domain.task;

import java.util.Optional;

/**
 * 导出任务仓储。生产实现是数据库版（export_task 表），
 * 状态转换必须用条件更新做 CAS：重复事件或并发执行时只有一个能抢占成功，
 * 终态不能被覆盖。内存实现只保留在测试代码里。
 */
public interface ExportTaskRepository {

    void save(ExportTask task);

    Optional<ExportTask> findById(String taskId);

    /** 按归属查询：别人的任务查不到，接口层统一按不存在处理（404）。 */
    Optional<ExportTask> findByIdAndOwner(String taskId, Long ownerId);

    /** QUEUED -&gt; RUNNING，抢占成功返回 true；非排队状态返回 false，调用方跳过。 */
    boolean tryMarkRunning(String taskId);

    /** 更新写入进度（封顶 99%，只增不减，仅 RUNNING 时生效）。 */
    void updateProgress(String taskId, int percent);

    /** RUNNING -&gt; SUCCESS。filePath 为空应抛 IllegalArgumentException。 */
    boolean trySucceed(String taskId, String filePath, String fileName, Long fileSize);

    /** QUEUED/RUNNING -&gt; FAILED，终态不覆盖。仅供已抢占执行的导出器/提交方调用。 */
    boolean tryFail(String taskId, String errorCode, String errorMessage);

    /**
     * 仅 QUEUED -&gt; FAILED。监听器分发失败时兜底用：任务若已被抢占为 RUNNING，
     * 说明有执行者在跑，重复事件的兜底不能把它改成 FAILED。
     */
    boolean tryFailFromQueued(String taskId, String errorCode, String errorMessage);
}
