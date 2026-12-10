package com.example.excelexport.domain.report;

import lombok.Data;

import java.math.BigDecimal;

/**
 * 按部门分组后的一行统计结果。
 */
@Data
public class DepartmentStatistics {

    private String department;
    /** 该部门员工人数，COUNT(*)。 */
    private Long employeeCount;
    /** 该部门月薪合计，SUM(salary)。 */
    private BigDecimal salarySum;
}
