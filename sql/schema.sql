-- 公司员工表。本脚手架的数据库里只建这一张表。
-- 导出任务的任务号、状态、进度、文件路径、错误信息放在进程内存中，不建任务表。
-- 重复执行本脚本会删除并重建 company_employee。

CREATE DATABASE IF NOT EXISTS excel_export
    DEFAULT CHARACTER SET utf8mb4
    DEFAULT COLLATE utf8mb4_general_ci;

USE excel_export;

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
