package com.example.excelexport.infrastructure.persistence.dataobject;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 部门统计 SQL 的查询结果映射。不是一张表。
 */
@Data
public class DepartmentStatisticsDO {

    private String department;
    private Long employeeCount;
    private BigDecimal salarySum;
}
