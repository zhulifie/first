package com.example.excelexport.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.report.DepartmentStatistics;
import com.example.excelexport.domain.report.DepartmentStatisticsRepository;
import com.example.excelexport.infrastructure.persistence.dataobject.DepartmentStatisticsDO;
import com.example.excelexport.infrastructure.persistence.mapper.DepartmentStatisticsMapper;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;

@Repository
public class DepartmentStatisticsRepositoryImpl implements DepartmentStatisticsRepository {

    private final DepartmentStatisticsMapper mapper;

    public DepartmentStatisticsRepositoryImpl(DepartmentStatisticsMapper mapper) {
        this.mapper = mapper;
    }

    @Override
    public long countDepartmentGroups(EmployeeExportQuery query) {
        Long count = mapper.countDepartmentGroups(query);
        return count == null ? 0L : count.longValue();
    }

    @Override
    public List<DepartmentStatistics> findDepartmentGroupPage(EmployeeExportQuery query, int pageNo, int pageSize) {
        if (pageNo < 1 || pageSize < 1) {
            throw new IllegalArgumentException("页码和每页行数都必须大于 0");
        }
        // 第三个参数 false：不让分页插件再生成一条 count，报表总数用手写子查询。
        Page<DepartmentStatisticsDO> page = new Page<DepartmentStatisticsDO>(pageNo, pageSize, false);
        List<DepartmentStatisticsDO> records = mapper.selectDepartmentGroupPage(page, query);
        List<DepartmentStatistics> result = new ArrayList<DepartmentStatistics>(records == null ? 0 : records.size());
        if (records != null) {
            for (DepartmentStatisticsDO record : records) {
                DepartmentStatistics item = new DepartmentStatistics();
                item.setDepartment(record.getDepartment());
                item.setEmployeeCount(record.getEmployeeCount());
                item.setSalarySum(record.getSalarySum());
                result.add(item);
            }
        }
        return result;
    }
}
