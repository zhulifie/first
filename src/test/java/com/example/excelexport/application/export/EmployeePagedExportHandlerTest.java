package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class EmployeePagedExportHandlerTest {

    @Test
    public void mapsOnePageAndDoesNotAskForMoreThanThatPage() {
        final List<Integer> requestedPages = new ArrayList<Integer>();
        final List<Integer> requestedSizes = new ArrayList<Integer>();
        CompanyEmployeeRepository repository = new CompanyEmployeeRepository() {
            @Override
            public long countBy(EmployeeExportQuery query) {
                return 2L;
            }

            @Override
            public List<CompanyEmployee> findPage(EmployeeExportQuery query, int pageNo, int pageSize) {
                requestedPages.add(pageNo);
                requestedSizes.add(pageSize);
                List<CompanyEmployee> page = new ArrayList<CompanyEmployee>();
                page.add(employee(1L, "E10001", "张伟", 1, 1, null));
                page.add(employee(2L, "E10002", "王芳", 2, 0, "备注"));
                return page;
            }
        };
        EmployeePagedExportHandler handler = new EmployeePagedExportHandler(repository);

        List<EmployeeExcelRow> rows = handler.fetchPage(EmployeeExportQuery.empty(), 3, 20);

        assertEquals(Collections.singletonList(3), requestedPages);
        assertEquals(Collections.singletonList(20), requestedSizes);
        assertEquals("男", rows.get(0).getGender());
        assertEquals("在职", rows.get(0).getStatus());
        assertEquals("12345.60", rows.get(0).getSalary());
        assertEquals("2020-01-02", rows.get(0).getHireDate());
        assertEquals("", rows.get(0).getRemark());
        assertEquals("女", rows.get(1).getGender());
        assertEquals("离职", rows.get(1).getStatus());
        assertEquals("备注", rows.get(1).getRemark());
        assertEquals(EmployeePagedExportHandler.CODE, handler.code());
        assertEquals(EmployeeExcelRow.class, handler.rowType());
    }

    private static CompanyEmployee employee(Long id, String no, String name, int gender, int status, String remark) {
        CompanyEmployee employee = new CompanyEmployee();
        employee.setId(id);
        employee.setEmployeeNo(no);
        employee.setName(name);
        employee.setGender(gender);
        employee.setDepartment("研发部");
        employee.setPosition("高级工程师");
        employee.setPhone("13800000000");
        employee.setEmail("a@example.com");
        employee.setHireDate(LocalDate.of(2020, 1, 2));
        employee.setSalary(new BigDecimal("12345.6"));
        employee.setStatus(status);
        employee.setAddress("北京市海淀区");
        employee.setRemark(remark);
        employee.setCreatedTime(LocalDateTime.of(2020, 1, 2, 9, 30, 0));
        employee.setUpdatedTime(LocalDateTime.of(2026, 6, 1, 18, 0, 0));
        return employee;
    }
}
