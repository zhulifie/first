package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.PagedExportHandler;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * 员工导出插件。新的导出照这个类写：换查询类型、行类型，以及这里的 count / fetchPage。
 * fetchPage 每次向仓储要一页，转成行对象后返回，不缓存全表。
 */
@Component
public class EmployeePagedExportHandler implements PagedExportHandler<EmployeeExportQuery, EmployeeExcelRow> {

    public static final String CODE = "company-employee";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final CompanyEmployeeRepository employeeRepository;

    public EmployeePagedExportHandler(CompanyEmployeeRepository employeeRepository) {
        this.employeeRepository = employeeRepository;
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
    public Class<EmployeeExcelRow> rowType() {
        return EmployeeExcelRow.class;
    }

    @Override
    public String sheetName() {
        return "公司员工";
    }

    @Override
    public String fileNamePrefix() {
        return "company-employee";
    }

    @Override
    public long count(EmployeeExportQuery query) {
        return employeeRepository.countBy(query);
    }

    @Override
    public List<EmployeeExcelRow> fetchPage(EmployeeExportQuery query, int pageNo, int pageSize) {
        List<CompanyEmployee> employees = employeeRepository.findPage(query, pageNo, pageSize);
        if (employees == null || employees.isEmpty()) {
            return new ArrayList<EmployeeExcelRow>();
        }
        List<EmployeeExcelRow> rows = new ArrayList<EmployeeExcelRow>(employees.size());
        for (CompanyEmployee employee : employees) {
            rows.add(toRow(employee));
        }
        return rows;
    }

    private static EmployeeExcelRow toRow(CompanyEmployee employee) {
        EmployeeExcelRow row = new EmployeeExcelRow();
        row.setId(employee.getId() == null ? "" : String.valueOf(employee.getId()));
        row.setEmployeeNo(text(employee.getEmployeeNo()));
        row.setName(text(employee.getName()));
        row.setGender(genderText(employee.getGender()));
        row.setDepartment(text(employee.getDepartment()));
        row.setPosition(text(employee.getPosition()));
        row.setPhone(text(employee.getPhone()));
        row.setEmail(text(employee.getEmail()));
        row.setHireDate(dateText(employee.getHireDate()));
        row.setSalary(money(employee.getSalary()));
        row.setStatus(statusText(employee.getStatus()));
        row.setAddress(text(employee.getAddress()));
        row.setRemark(text(employee.getRemark()));
        row.setCreatedTime(dateTimeText(employee.getCreatedTime()));
        row.setUpdatedTime(dateTimeText(employee.getUpdatedTime()));
        return row;
    }

    private static String text(String value) {
        return value == null ? "" : value;
    }

    private static String genderText(Integer gender) {
        if (gender == null) {
            return "";
        }
        if (gender.intValue() == 1) {
            return "男";
        }
        if (gender.intValue() == 2) {
            return "女";
        }
        return String.valueOf(gender);
    }

    private static String statusText(Integer status) {
        if (status == null) {
            return "";
        }
        if (status.intValue() == 1) {
            return "在职";
        }
        if (status.intValue() == 0) {
            return "离职";
        }
        return String.valueOf(status);
    }

    private static String money(BigDecimal salary) {
        if (salary == null) {
            return "";
        }
        return salary.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String dateText(LocalDate value) {
        return value == null ? "" : value.format(DATE);
    }

    private static String dateTimeText(LocalDateTime value) {
        return value == null ? "" : value.format(DATE_TIME);
    }
}
