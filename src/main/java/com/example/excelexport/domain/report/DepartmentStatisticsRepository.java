package com.example.excelexport.domain.report;

import com.example.excelexport.domain.employee.EmployeeExportQuery;

import java.util.List;

/**
 * 部门统计报表的查询端口。两个方法都在数据库里分组，不把明细查出来再在内存分组。
 */
public interface DepartmentStatisticsRepository {

    /**
     * 分组之后的行数（部门个数），用手写子查询：
     * {@code SELECT COUNT(*) FROM (SELECT department FROM company_employee WHERE ... GROUP BY department) t}
     */
    long countDepartmentGroups(EmployeeExportQuery query);

    /**
     * 分组之后结果集的一页：GROUP BY department ORDER BY department LIMIT offset, pageSize。
     * department 能唯一确定一组，所以翻页不会重复或漏行。
     */
    List<DepartmentStatistics> findDepartmentGroupPage(EmployeeExportQuery query, int pageNo, int pageSize);
}
