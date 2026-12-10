package com.example.excelexport.domain.report;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 部门统计报表导出的一行。
 */
@Data
public class DepartmentStatisticsExcelRow {

    @ExcelProperty(value = "部门", index = 0)
    private String department;

    @ExcelProperty(value = "人数", index = 1)
    private String employeeCount;

    @ExcelProperty(value = "薪资合计", index = 2)
    private String salarySum;
}
