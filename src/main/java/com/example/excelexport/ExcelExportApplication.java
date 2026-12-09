package com.example.excelexport;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 启动类。四层代码都在本包下面，由组件扫描装入容器。
 * Mapper 只放在基础设施层，这里用字符串扫描，避免启动类引用 Mapper 类型。
 */
@SpringBootApplication
@MapperScan("com.example.excelexport.infrastructure.persistence.mapper")
public class ExcelExportApplication {

    public static void main(String[] args) {
        SpringApplication.run(ExcelExportApplication.class, args);
    }
}
