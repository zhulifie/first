package com.example.excelexport.infrastructure.persistence.dataobject;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * company_employee 的持久化对象，只在基础设施层使用。
 */
@Data
@TableName("company_employee")
public class CompanyEmployeeDO {

    @TableId(type = IdType.AUTO)
    private Long id;
    private String employeeNo;
    private String name;
    private Integer gender;
    private String department;
    private String position;
    private String phone;
    private String email;
    private LocalDate hireDate;
    private BigDecimal salary;
    private Integer status;
    private String address;
    private String remark;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
