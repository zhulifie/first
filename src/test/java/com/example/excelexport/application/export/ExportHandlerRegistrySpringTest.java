package com.example.excelexport.application.export;

import com.example.excelexport.domain.employee.CompanyEmployee;
import com.example.excelexport.domain.employee.CompanyEmployeeRepository;
import com.example.excelexport.domain.employee.EmployeeExcelRow;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.domain.export.PagedExportHandler;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringJUnitConfig(ExportHandlerRegistrySpringTest.Config.class)
public class ExportHandlerRegistrySpringTest {

    @Autowired
    private ExportHandlerRegistry registry;

    @Test
    public void employeeHandlerIsDiscoveredByCode() {
        PagedExportHandler<EmployeeExportQuery, EmployeeExcelRow> handler =
                registry.require(EmployeePagedExportHandler.CODE);
        assertEquals(EmployeeExcelRow.class, handler.rowType());
        assertEquals(EmployeeExportQuery.class, handler.queryType());
        assertEquals(1L, handler.count(EmployeeExportQuery.empty()));
        assertEquals(0, handler.fetchPage(EmployeeExportQuery.empty(), 1, 20).size());
    }

    @Configuration
    static class Config {
        @Bean
        public CompanyEmployeeRepository companyEmployeeRepository() {
            return new CompanyEmployeeRepository() {
                @Override
                public long countBy(EmployeeExportQuery query) {
                    return 1L;
                }

                @Override
                public List<CompanyEmployee> findPage(EmployeeExportQuery query, int pageNo, int pageSize) {
                    return Collections.emptyList();
                }
            };
        }

        @Bean
        public EmployeePagedExportHandler employeePagedExportHandler(CompanyEmployeeRepository repository) {
            return new EmployeePagedExportHandler(repository);
        }

        @Bean
        public ExportHandlerRegistry exportHandlerRegistry(List<PagedExportHandler<?, ?>> handlers) {
            return new ExportHandlerRegistry(handlers);
        }
    }
}
