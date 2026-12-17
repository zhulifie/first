-- 已有库迁移：新增用户表和导出任务表（不删现有数据，可重复执行）。
-- 新库直接执行 schema.sql 即可，不要两个都跑出重复表（本脚本用 IF NOT EXISTS，跑了也无害）。
-- 执行前请先备份；执行后需设置环境变量 DB_USERNAME / DB_PASSWORD / JWT_SECRET 再启动应用。

USE excel_export;

CREATE TABLE IF NOT EXISTS app_user (
    id            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    username      VARCHAR(32)  NOT NULL COMMENT '用户名',
    password_hash VARCHAR(100) NOT NULL COMMENT 'BCrypt 密码哈希',
    created_time  DATETIME     NOT NULL COMMENT '创建时间',
    updated_time  DATETIME     NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_app_user_username (username)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = '登录用户';

CREATE TABLE IF NOT EXISTS export_task (
    id               VARCHAR(64)   NOT NULL COMMENT '任务号（UUID）',
    owner_id         BIGINT        NOT NULL COMMENT '提交用户 app_user.id',
    export_code      VARCHAR(128)  NOT NULL COMMENT '导出编码',
    scene            VARCHAR(64)            DEFAULT NULL COMMENT '导出场景',
    status           VARCHAR(32)   NOT NULL COMMENT '状态：QUEUED/RUNNING/SUCCESS/FAILED',
    progress_percent INT           NOT NULL DEFAULT 0 COMMENT '进度百分比 0-100',
    file_name        VARCHAR(255)           DEFAULT NULL COMMENT '导出文件名（对外展示）',
    file_path        VARCHAR(1024)          DEFAULT NULL COMMENT '文件内部定位符（绝对路径，不对外返回）',
    file_size        BIGINT                 DEFAULT NULL COMMENT '文件大小（字节）',
    error_code       VARCHAR(64)            DEFAULT NULL COMMENT '通用错误码（对外返回）',
    error_message    VARCHAR(500)           DEFAULT NULL COMMENT '内部错误信息（不对外返回）',
    query_params     TEXT                   COMMENT '查询参数留痕（JSON 文本）',
    version          INT           NOT NULL DEFAULT 0 COMMENT '状态变更计数（CAS 靠 status 条件）',
    created_time     DATETIME      NOT NULL COMMENT '创建时间',
    updated_time     DATETIME      NOT NULL COMMENT '更新时间',
    finished_time    DATETIME               DEFAULT NULL COMMENT '完成时间（成功或失败）',
    PRIMARY KEY (id),
    KEY idx_export_task_owner_created (owner_id, created_time),
    KEY idx_export_task_status_created (status, created_time),
    CONSTRAINT fk_export_task_owner FOREIGN KEY (owner_id) REFERENCES app_user (id)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = '异步导出任务';
