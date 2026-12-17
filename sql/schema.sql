-- 公司员工表、用户表（JWT 鉴权）和导出任务表。
-- 导出任务落在 export_task 表中，重启后仍可查询/下载；文件本身仍存本机目录。
-- 重复执行本脚本会删除并重建下面三张表（已有库请改用 migration 脚本，不要直接重跑本脚本）。

CREATE DATABASE IF NOT EXISTS excel_export
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_general_ci;

USE excel_export;

DROP TABLE IF EXISTS export_task;
DROP TABLE IF EXISTS app_user;
DROP TABLE IF EXISTS company_employee;

CREATE TABLE company_employee (
    id            BIGINT         NOT NULL AUTO_INCREMENT COMMENT '主键',
    employee_no   VARCHAR(32)    NOT NULL COMMENT '工号',
    name          VARCHAR(64)    NOT NULL COMMENT '姓名',
    gender        TINYINT        NOT NULL COMMENT '性别：1男 2女',
    department    VARCHAR(64)    NOT NULL COMMENT '部门',
    position      VARCHAR(64)    NOT NULL COMMENT '职位',
    phone         VARCHAR(20)    NOT NULL COMMENT '手机号',
    email         VARCHAR(128)   NOT NULL COMMENT '邮箱',
    hire_date     DATE           NOT NULL COMMENT '入职日期',
    salary        DECIMAL(12, 2) NOT NULL COMMENT '月薪（元）',
    status        TINYINT        NOT NULL COMMENT '状态：1在职 0离职',
    address       VARCHAR(255)   NOT NULL COMMENT '联系地址',
    remark        VARCHAR(500)            DEFAULT NULL COMMENT '备注',
    created_time  DATETIME       NOT NULL COMMENT '创建时间',
    updated_time  DATETIME       NOT NULL COMMENT '更新时间',
    PRIMARY KEY (id),
    UNIQUE KEY uk_employee_no (employee_no),
    KEY idx_dept_status (department, status)
) ENGINE = InnoDB
  DEFAULT CHARSET = utf8mb4
  COMMENT = '公司员工';

CREATE TABLE app_user (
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

CREATE TABLE export_task (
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
