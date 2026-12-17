package com.example.excelexport.infrastructure.config;

import com.example.excelexport.domain.export.ExcelDocumentWriterFactory;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbookFactory;
import com.example.excelexport.domain.export.MultiSheetStreamingExcelExporter;
import com.example.excelexport.domain.export.StatisticsReportExcelExporter;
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

    public ExportInfrastructureConfig(@Value("${export.page-size:1000}") int pageSize) {
        // 启动期校验：太小会产生海量分页查询和进度更新，太大有把整表拉进内存的风险。
        if (pageSize < 100 || pageSize > 5000) {
            throw new IllegalArgumentException(
                    "export.page-size 必须在 100 到 5000 之间，当前值: " + pageSize);
        }
    }

    @Bean
    public StreamingExcelExporter streamingExcelExporter(FileStorage fileStorage,
                                                         ExcelDocumentWriterFactory excelDocumentWriterFactory,
                                                         ExportTaskRepository exportTaskRepository) {
        return new StreamingExcelExporter(fileStorage, excelDocumentWriterFactory, exportTaskRepository);
    }

    /**
     * 多 sheet 导出。{@code export.sheet-max-data-rows} 是单个 sheet 的数据行上限，
     * 默认 1,048,575（xlsx 单 sheet 1,048,576 行减去 1 行表头）。
     */
    @Bean
    public MultiSheetStreamingExcelExporter multiSheetStreamingExcelExporter(
            FileStorage fileStorage,
            MultiSheetExcelWorkbookFactory multiSheetExcelWorkbookFactory,
            ExportTaskRepository exportTaskRepository,
            @Value("${export.sheet-max-data-rows:1048575}") int maxDataRowsPerSheet) {
        return new MultiSheetStreamingExcelExporter(
                fileStorage, multiSheetExcelWorkbookFactory, exportTaskRepository, maxDataRowsPerSheet);
    }

    /**
     * 统计报表导出。
     */
    @Bean
    public StatisticsReportExcelExporter statisticsReportExcelExporter(FileStorage fileStorage,
                                                                       ExcelDocumentWriterFactory excelDocumentWriterFactory,
                                                                       ExportTaskRepository exportTaskRepository) {
        return new StatisticsReportExcelExporter(fileStorage, excelDocumentWriterFactory, exportTaskRepository);
    }
}
