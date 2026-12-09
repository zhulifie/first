package com.example.excelexport.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.example.excelexport.infrastructure.persistence.dataobject.CompanyEmployeeDO;
import org.apache.ibatis.annotations.Mapper;

@Mapper
public interface CompanyEmployeeMapper extends BaseMapper<CompanyEmployeeDO> {
}
