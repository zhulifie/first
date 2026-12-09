package com.example.excelexport.interfaces.dto;

import lombok.Data;

/**
 * 提交员工导出的请求体。每个字段都可以不传。
 */
@Data
public class EmployeeExportRequest {

    /** 姓名，模糊匹配。 */
    private String name;
    /** 部门，精确匹配。 */
    private String department;
    /** 职位，精确匹配。 */
    private String position;
    /** 1 男，2 女。 */
    private Integer gender;
    /** 1 在职，0 离职。 */
    private Integer status;
}
