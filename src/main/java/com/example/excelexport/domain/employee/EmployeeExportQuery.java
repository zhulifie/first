package com.example.excelexport.domain.employee;

import lombok.Value;

/**
 * 员工导出的查询参数。新增一种导出时，照此另写一个查询类型即可。
 * 字段都可空：空条件表示不按该列过滤。
 */
@Value
public class EmployeeExportQuery {

    String name;
    String department;
    String position;
    /** 1 男，2 女。 */
    Integer gender;
    /** 1 在职，0 离职。 */
    Integer status;

    public static EmployeeExportQuery empty() {
        return new EmployeeExportQuery(null, null, null, null, null);
    }
}
