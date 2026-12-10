package com.example.excelexport.infrastructure.excel;

import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbook;
import com.example.excelexport.domain.report.DepartmentStatisticsExcelRow;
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
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class EasyExcelMultiSheetWorkbookTest {

    @TempDir
    Path tempDir;

    @Test
    public void switchesSheetsWithDifferentRowTypesAndKeepsHeaderOnlySheets() throws Exception {
        Path file = tempDir.resolve("multi.xlsx");
        MultiSheetExcelWorkbook workbook = new EasyExcelMultiSheetWorkbookFactory().open(file);
        workbook.startSheet(0, "在职员工", EmployeeExcelRow.class);
        workbook.write(employee("张伟"));
        workbook.write(employee("王芳"));
        workbook.startSheet(1, "在职员工_2", EmployeeExcelRow.class);
        workbook.write(employee("李娜"));
        workbook.startSheet(2, "离职员工", EmployeeExcelRow.class);
        workbook.write(Collections.emptyList());
        // 建了但没 write 的 sheet，关闭时补表头。
        workbook.startSheet(3, "部门统计", DepartmentStatisticsExcelRow.class);
        workbook.close();

        try (Workbook read = WorkbookFactory.create(file.toFile())) {
            assertEquals(4, read.getNumberOfSheets());
            assertEquals("在职员工", read.getSheetName(0));
            assertEquals("在职员工_2", read.getSheetName(1));
            assertEquals("离职员工", read.getSheetName(2));
            assertEquals("部门统计", read.getSheetName(3));

            Sheet active = read.getSheetAt(0);
            assertEquals("员工ID", active.getRow(0).getCell(0).getStringCellValue());
            assertEquals("张伟", active.getRow(1).getCell(2).getStringCellValue());
            assertEquals("王芳", active.getRow(2).getCell(2).getStringCellValue());
            assertEquals(2, active.getLastRowNum());

            assertEquals("李娜", read.getSheetAt(1).getRow(1).getCell(2).getStringCellValue());

            Sheet departed = read.getSheetAt(2);
            assertNotNull(departed.getRow(0));
            assertEquals("姓名", departed.getRow(0).getCell(2).getStringCellValue());
            assertEquals(0, departed.getLastRowNum());

            Sheet report = read.getSheetAt(3);
            assertEquals("部门", report.getRow(0).getCell(0).getStringCellValue());
            assertEquals("人数", report.getRow(0).getCell(1).getStringCellValue());
            assertEquals("薪资合计", report.getRow(0).getCell(2).getStringCellValue());
            assertEquals(0, report.getLastRowNum());
        }
    }

    private static List<EmployeeExcelRow> employee(String name) {
        EmployeeExcelRow row = new EmployeeExcelRow();
        row.setId("1");
        row.setEmployeeNo("E1");
        row.setName(name);
        List<EmployeeExcelRow> rows = new ArrayList<EmployeeExcelRow>();
        rows.add(row);
        return rows;
    }
}
