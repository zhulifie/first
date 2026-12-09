package com.example.excelexport.infrastructure.excel;

import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.export.ExcelDocumentWriter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class EasyExcelDocumentWriterTest {

    @TempDir
    Path tempDir;

    @Test
    public void appendsPagesAndWritesHeaderForEmptyInput() throws Exception {
        EasyExcelDocumentWriterFactory factory = new EasyExcelDocumentWriterFactory();
        Path file = tempDir.resolve("employees.xlsx");
        ExcelDocumentWriter writer = factory.open(file, EmployeeExcelRow.class, "公司员工");
        writer.write(page("张伟"));
        writer.write(page("王芳"));
        writer.close();

        try (Workbook workbook = WorkbookFactory.create(file.toFile())) {
            Sheet sheet = workbook.getSheet("公司员工");
            Row header = sheet.getRow(0);
            assertEquals("员工ID", header.getCell(0).getStringCellValue());
            assertEquals("工号", header.getCell(1).getStringCellValue());
            assertEquals("姓名", header.getCell(2).getStringCellValue());
            assertEquals("更新时间", header.getCell(14).getStringCellValue());
            assertEquals("张伟", sheet.getRow(1).getCell(2).getStringCellValue());
            assertEquals("王芳", sheet.getRow(2).getCell(2).getStringCellValue());
            assertEquals(2, sheet.getLastRowNum());
        }

        Path empty = tempDir.resolve("empty.xlsx");
        ExcelDocumentWriter emptyWriter = factory.open(empty, EmployeeExcelRow.class, "公司员工");
        emptyWriter.write(Collections.emptyList());
        emptyWriter.close();
        try (Workbook workbook = WorkbookFactory.create(empty.toFile())) {
            Row header = workbook.getSheetAt(0).getRow(0);
            assertEquals("姓名", header.getCell(2).getStringCellValue());
            assertEquals(0, workbook.getSheetAt(0).getLastRowNum());
        }
    }

    private static List<EmployeeExcelRow> page(String name) {
        EmployeeExcelRow row = new EmployeeExcelRow();
        row.setId("1");
        row.setEmployeeNo("E10001");
        row.setName(name);
        row.setGender("男");
        row.setDepartment("研发部");
        row.setPosition("高级工程师");
        row.setPhone("13800000000");
        row.setEmail("a@example.com");
        row.setHireDate("2020-01-02");
        row.setSalary("12345.60");
        row.setStatus("在职");
        row.setAddress("北京市海淀区");
        row.setRemark("");
        row.setCreatedTime("2020-01-02 09:30:00");
        row.setUpdatedTime("2026-06-01 18:00:00");
        List<EmployeeExcelRow> rows = new ArrayList<EmployeeExcelRow>();
        rows.add(row);
        return rows;
    }
}
