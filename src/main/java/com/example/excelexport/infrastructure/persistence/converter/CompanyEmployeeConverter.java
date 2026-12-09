package com.example.excelexport.infrastructure.persistence.converter;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.infrastructure.persistence.dataobject.CompanyEmployeeDO;

public final class CompanyEmployeeConverter {

    private CompanyEmployeeConverter() {
    }

    public static CompanyEmployee toDomain(CompanyEmployeeDO row) {
        CompanyEmployee employee = new CompanyEmployee();
        employee.setId(row.getId());
        employee.setEmployeeNo(row.getEmployeeNo());
        employee.setName(row.getName());
        employee.setGender(row.getGender());
        employee.setDepartment(row.getDepartment());
        employee.setPosition(row.getPosition());
        employee.setPhone(row.getPhone());
        employee.setEmail(row.getEmail());
        employee.setHireDate(row.getHireDate());
        employee.setSalary(row.getSalary());
        employee.setStatus(row.getStatus());
        employee.setAddress(row.getAddress());
        employee.setRemark(row.getRemark());
        employee.setCreatedTime(row.getCreatedTime());
        employee.setUpdatedTime(row.getUpdatedTime());
        return employee;
    }
}
