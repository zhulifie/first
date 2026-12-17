package com.example.excelexport.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.excelexport.infrastructure.persistence.dataobject.ExportTaskDO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

/**
 * export_task 的 Mapper。
 *
 * <p>状态转换全部写成带前置状态条件的单条 UPDATE（数据库层面的 CAS）：
 * 只有当前状态符合预期时才更新并返回 1，状态已被别人改掉时返回 0。
 * 这样重复投递的事件、并发的成功/失败回调里只有一个能抢占成功，
 * 不需要先查再改，也不需要额外的分布式锁。</p>
 */
@Mapper
public interface ExportTaskMapper extends BaseMapper<ExportTaskDO> {

    /**
     * QUEUED -&gt; RUNNING。重复事件第二次调用时状态已不是 QUEUED，返回 0。
     */
    @Update("UPDATE export_task SET status = 'RUNNING', updated_time = NOW(), version = version + 1 "
            + "WHERE id = #{id} AND status = 'QUEUED'")
    int tryMarkRunning(@Param("id") String id);

    /**
     * 只在 RUNNING 时更新进度，且只增不减（CASE WHEN 写法同时兼容 MySQL 与 H2）。
     * 进度封顶由调用方钳制到 99，100 只由 trySucceed 写入。
     */
    @Update("UPDATE export_task SET progress_percent = #{percent}, "
            + "updated_time = NOW(), version = version + 1 "
            + "WHERE id = #{id} AND status = 'RUNNING' "
            + "AND (progress_percent IS NULL OR progress_percent < #{percent})")
    int updateProgress(@Param("id") String id, @Param("percent") int percent);

    /**
     * RUNNING -&gt; SUCCESS，同时清掉可能残留的错误信息并写 finished_time。
     * 已成功/已失败的任务不会被覆盖，返回 0。
     */
    @Update("UPDATE export_task SET status = 'SUCCESS', progress_percent = 100, "
            + "file_path = #{filePath}, file_name = #{fileName}, file_size = #{fileSize}, "
            + "error_code = NULL, error_message = NULL, "
            + "finished_time = NOW(), updated_time = NOW(), version = version + 1 "
            + "WHERE id = #{id} AND status = 'RUNNING'")
    int trySucceed(@Param("id") String id,
                   @Param("filePath") String filePath,
                   @Param("fileName") String fileName,
                   @Param("fileSize") Long fileSize);

    /**
     * QUEUED/RUNNING -&gt; FAILED。已经 SUCCESS 的任务不会被迟到的失败回调覆盖，返回 0。
     */
    @Update("UPDATE export_task SET status = 'FAILED', "
            + "error_code = #{errorCode}, error_message = #{errorMessage}, "
            + "finished_time = NOW(), updated_time = NOW(), version = version + 1 "
            + "WHERE id = #{id} AND status IN ('QUEUED', 'RUNNING')")
    int tryFail(@Param("id") String id,
                @Param("errorCode") String errorCode,
                @Param("errorMessage") String errorMessage);

    /**
     * 仅 QUEUED -&gt; FAILED。监听器分发失败兜底：RUNNING 的任务归执行者收尾，
     * 重复事件不能把它打成 FAILED。
     */
    @Update("UPDATE export_task SET status = 'FAILED', "
            + "error_code = #{errorCode}, error_message = #{errorMessage}, "
            + "finished_time = NOW(), updated_time = NOW(), version = version + 1 "
            + "WHERE id = #{id} AND status = 'QUEUED'")
    int tryFailFromQueued(@Param("id") String id,
                          @Param("errorCode") String errorCode,
                          @Param("errorMessage") String errorMessage);
}
