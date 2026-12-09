package com.example.excelexport.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.infrastructure.persistence.converter.CompanyEmployeeConverter;
import com.example.excelexport.infrastructure.persistence.dataobject.CompanyEmployeeDO;
import com.example.excelexport.infrastructure.persistence.mapper.CompanyEmployeeMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

/**
 * 用 MyBatis-Plus 分页插件每次只取一页。Page 对象不往外传，避免调用方持有整段查询结果。
 */
@Repository
public class CompanyEmployeeRepositoryImpl implements CompanyEmployeeRepository {

    private final CompanyEmployeeMapper employeeMapper;

    public CompanyEmployeeRepositoryImpl(CompanyEmployeeMapper employeeMapper) {
        this.employeeMapper = employeeMapper;
    }

    @Override
    public long countBy(EmployeeExportQuery query) {
        Long count = employeeMapper.selectCount(filters(query));
        return count == null ? 0L : count.longValue();
    }

    @Override
    public List<CompanyEmployee> findPage(EmployeeExportQuery query, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1) {
            throw new IllegalArgumentException("页码和每页行数都必须大于 0");
        }
        LambdaQueryWrapper<CompanyEmployeeDO> wrapper = filters(query);
        wrapper.orderByAsc(CompanyEmployeeDO::getId);
        Page<CompanyEmployeeDO> page = employeeMapper.selectPage(
                new Page<CompanyEmployeeDO>(pageNo, pageSize, false), wrapper);
        List<CompanyEmployeeDO> records = page.getRecords();
        List<CompanyEmployee> employees = new ArrayList<CompanyEmployee>(records == null ? 0 : records.size());
        if (records != null) {
            for (CompanyEmployeeDO record : records) {
                employees.add(CompanyEmployeeConverter.toDomain(record));
            }
        }
        return employees;
    }

    private static LambdaQueryWrapper<CompanyEmployeeDO> filters(EmployeeExportQuery query) {
        LambdaQueryWrapper<CompanyEmployeeDO> wrapper = new LambdaQueryWrapper<CompanyEmployeeDO>();
        if (query == null) {
            return wrapper;
        }
        if (hasText(query.getName())) {
            wrapper.like(CompanyEmployeeDO::getName, query.getName().trim());
        }
        if (hasText(query.getDepartment())) {
            wrapper.eq(CompanyEmployeeDO::getDepartment, query.getDepartment().trim());
        }
        if (hasText(query.getPosition())) {
            wrapper.eq(CompanyEmployeeDO::getPosition, query.getPosition().trim());
        }
        if (query.getGender() != null) {
            wrapper.eq(CompanyEmployeeDO::getGender, query.getGender());
        }
        if (query.getStatus() != null) {
            wrapper.eq(CompanyEmployeeDO::getStatus, query.getStatus());
        }
        return wrapper;
    }

    private static boolean hasText(String value) {
        return value != null && value.trim().length() > 0;
    }
}
