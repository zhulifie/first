package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.StatisticsReportExportHandler;
import com.example.excelexport.domain.report.DepartmentStatistics;
import com.example.excelexport.domain.report.DepartmentStatisticsExcelRow;
import com.example.excelexport.domain.report.DepartmentStatisticsRepository;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * 统计报表导出示例：按部门分组，导出 部门 / 人数 / 薪资合计。
 * 提交入口 {@code POST /api/employees/exports/department-report}。
 *
 * <p>count 是分组后的部门个数（子查询），fetchPage 是分组后结果的一页（GROUP BY 后 ORDER BY department 再 LIMIT）。
 */
@Component
public class DepartmentStatisticsReportHandler
        implements StatisticsReportExportHandler<EmployeeExportQuery, DepartmentStatisticsExcelRow> {

    public static final String CODE = "department-statistics-report";

    private final DepartmentStatisticsRepository repository;

    public DepartmentStatisticsReportHandler(DepartmentStatisticsRepository repository) {
        this.repository = repository;
    }

    @Override
    public String code() {
        return CODE;
    }

    @Override
    public Class<EmployeeExportQuery> queryType() {
        return EmployeeExportQuery.class;
    }

    @Override
    public Class<DepartmentStatisticsExcelRow> rowType() {
        return DepartmentStatisticsExcelRow.class;
    }

    @Override
    public String sheetName() {
        return "部门统计";
    }

    @Override
    public String fileNamePrefix() {
        return "department-statistics-report";
    }

    @Override
    public long count(EmployeeExportQuery query) {
        return repository.countDepartmentGroups(query);
    }

    @Override
    public List<DepartmentStatisticsExcelRow> fetchPage(EmployeeExportQuery query, int pageNo, int pageSize) {
        List<DepartmentStatistics> groups = repository.findDepartmentGroupPage(query, pageNo, pageSize);
        List<DepartmentStatisticsExcelRow> rows = new ArrayList<DepartmentStatisticsExcelRow>(
                groups == null ? 0 : groups.size());
        if (groups != null) {
            for (DepartmentStatistics group : groups) {
                DepartmentStatisticsExcelRow row = new DepartmentStatisticsExcelRow();
                row.setDepartment(group.getDepartment() == null ? "" : group.getDepartment());
                row.setEmployeeCount(group.getEmployeeCount() == null ? "0" : String.valueOf(group.getEmployeeCount()));
                row.setSalarySum(money(group.getSalarySum()));
                rows.add(row);
            }
        }
        return rows;
    }

    private static String money(BigDecimal value) {
        if (value == null) {
            return "0.00";
        }
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
}
