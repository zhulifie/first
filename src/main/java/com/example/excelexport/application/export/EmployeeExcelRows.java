package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.EmployeeExcelRow;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * 员工领域对象转成 Excel 行。给多 sheet 导出的各个 sheet 用，保证每个 sheet 的列和格式一致。
 * 单 sheet 的 {@link EmployeePagedExportHandler} 保持原来的写法，不改它。
 */
final class EmployeeExcelRows {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private EmployeeExcelRows() {
    }

    static EmployeeExcelRow toRow(CompanyEmployee employee) {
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
