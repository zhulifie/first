package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.ExportSheet;
import com.example.excelexport.domain.export.MultiSheetExportDefinition;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 多 sheet 导出示例：一个工作簿两个 sheet，「在职员工」和「离职员工」。
 * 提交入口 {@code POST /api/employees/exports/status-sheets}。
 */
@Component
public class EmployeeStatusMultiSheetExportDefinition implements MultiSheetExportDefinition<EmployeeExportQuery> {

    public static final String CODE = "company-employee-status-sheets";

    private final List<ExportSheet<EmployeeExportQuery, ?>> sheets;

    public EmployeeStatusMultiSheetExportDefinition(CompanyEmployeeRepository employeeRepository) {
        List<ExportSheet<EmployeeExportQuery, ?>> list = new ArrayList<ExportSheet<EmployeeExportQuery, ?>>();
        list.add(new EmployeeStatusExportSheet(employeeRepository, "在职员工", 1));
        list.add(new EmployeeStatusExportSheet(employeeRepository, "离职员工", 0));
        this.sheets = Collections.unmodifiableList(list);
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
    public String fileNamePrefix() {
        return "company-employee-status-sheets";
    }

    @Override
    public List<? extends ExportSheet<EmployeeExportQuery, ?>> sheets() {
        return sheets;
    }
}
