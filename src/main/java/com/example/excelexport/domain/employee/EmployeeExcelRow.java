package com.example.excelexport.domain.employee;

import com.alibaba.excel.annotation.ExcelProperty;
import lombok.Data;

/**
 * 员工导出的一行。列标题由 {@link ExcelProperty} 声明，真正写文件的是基础设施层的 EasyExcel。
 * 新增导出时复制这种行类型，改字段即可，不必改写出组件。
 */
@Data
public class EmployeeExcelRow {

    @ExcelProperty(value = "员工ID", index = 0)
    private String id;

    @ExcelProperty(value = "工号", index = 1)
    private String employeeNo;

    @ExcelProperty(value = "姓名", index = 2)
    private String name;

    @ExcelProperty(value = "性别", index = 3)
    private String gender;

    @ExcelProperty(value = "部门", index = 4)
    private String department;

    @ExcelProperty(value = "职位", index = 5)
    private String position;

    @ExcelProperty(value = "手机号", index = 6)
    private String phone;

    @ExcelProperty(value = "邮箱", index = 7)
    private String email;

    @ExcelProperty(value = "入职日期", index = 8)
    private String hireDate;

    @ExcelProperty(value = "月薪", index = 9)
    private String salary;

    @ExcelProperty(value = "状态", index = 10)
    private String status;

    @ExcelProperty(value = "联系地址", index = 11)
    private String address;

    @ExcelProperty(value = "备注", index = 12)
    private String remark;

    @ExcelProperty(value = "创建时间", index = 13)
    private String createdTime;

    @ExcelProperty(value = "更新时间", index = 14)
    private String updatedTime;
}
