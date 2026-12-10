package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.ExportSheet;

import java.util.ArrayList;
import java.util.List;

/**
 * 多 sheet 员工导出里的一个 sheet：固定一个在职状态（1 在职 / 0 离职），
 * 其余过滤条件（姓名、部门、职位、性别）沿用提交时的查询参数。
 * 不是 Spring Bean，由 {@link EmployeeStatusMultiSheetExportDefinition} 组装。
 */
public class EmployeeStatusExportSheet implements ExportSheet<EmployeeExportQuery, EmployeeExcelRow> {

    private final CompanyEmployeeRepository employeeRepository;
    private final String sheetName;
    private final int status;

    public EmployeeStatusExportSheet(CompanyEmployeeRepository employeeRepository, String sheetName, int status) {
        this.employeeRepository = employeeRepository;
        this.sheetName = sheetName;
        this.status = status;
    }

    @Override
    public String sheetName() {
        return sheetName;
    }

    @Override
    public Class<EmployeeExcelRow> rowType() {
        return EmployeeExcelRow.class;
    }

    @Override
    public long count(EmployeeExportQuery query) {
        return employeeRepository.countBy(withStatus(query));
    }

    @Override
    public List<EmployeeExcelRow> fetchPage(EmployeeExportQuery query, int pageNo, int pageSize) {
        List<CompanyEmployee> employees = employeeRepository.findPage(withStatus(query), pageNo, pageSize);
        if (employees == null || employees.isEmpty()) {
            return new ArrayList<EmployeeExcelRow>();
        }
        List<EmployeeExcelRow> rows = new ArrayList<EmployeeExcelRow>(employees.size());
        for (CompanyEmployee employee : employees) {
            rows.add(EmployeeExcelRows.toRow(employee));
        }
        return rows;
    }

    private EmployeeExportQuery withStatus(EmployeeExportQuery query) {
        if (query == null) {
            return new EmployeeExportQuery(null, null, null, null, Integer.valueOf(status));
        }
        return new EmployeeExportQuery(
                query.getName(),
                query.getDepartment(),
                query.getPosition(),
                query.getGender(),
                Integer.valueOf(status));
    }
}
