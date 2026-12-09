package com.example.excelexport.domain.employee;

import java.util.List;

/**
 * 员工仓储。分页方法每次只返回一页，调用方用完即可释放。
 */
public interface CompanyEmployeeRepository {

    long countBy(EmployeeExportQuery query);

    List<CompanyEmployee> findPage(EmployeeExportQuery query, int pageNo, int pageSize);
}
