package com.example.excelexport.domain.employee;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 公司员工。与表 company_employee 一一对应，不带 MyBatis 注解。
 */
@Data
public class CompanyEmployee {

    private Long id;
    private String employeeNo;
    private String name;
    /** 1 男，2 女。 */
    private Integer gender;
    private String department;
    private String position;
    private String phone;
    private String email;
    private LocalDate hireDate;
    private BigDecimal salary;
    /** 1 在职，0 离职。 */
    private Integer status;
    private String address;
    private String remark;
    private LocalDateTime createdTime;
    private LocalDateTime updatedTime;
}
