package com.example.excelexport.infrastructure.config;

import com.example.excelexport.domain.export.ExcelDocumentWriterFactory;
import com.example.excelexport.domain.export.StreamingExcelExporter;
import com.example.excelexport.domain.storage.FileStorage;
import com.example.excelexport.domain.task.ExportTaskRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 把领域层的纯 Java 导出引擎装进容器。领域类本身不依赖 Spring。
 */
@Configuration
public class ExportInfrastructureConfig {

    public ExportInfrastructureConfig(@Value("${export.page-size:20}") int pageSize) {
        if (pageSize <= 0) {
            throw new IllegalArgumentException("export.page-size 必须大于 0，当前值: " + pageSize);
        }
    }

    @Bean
    public StreamingExcelExporter streamingExcelExporter(FileStorage fileStorage,
                                                         ExcelDocumentWriterFactory excelDocumentWriterFactory,
                                                         ExportTaskRepository exportTaskRepository) {
        return new StreamingExcelExporter(fileStorage, excelDocumentWriterFactory, exportTaskRepository);
    }
}
