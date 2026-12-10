package com.example.excelexport.application.export;

import com.example.excelexport.domain.export.ExportScene;
import com.example.excelexport.domain.export.MultiSheetExportDefinition;
import com.example.excelexport.domain.export.PagedExportHandler;
import com.example.excelexport.domain.export.StatisticsReportExportHandler;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 按导出编码判断它属于哪个导出场景，并取出对应的处理器。
 * 三种场景各自注册：单 sheet 用 {@link PagedExportHandler}，多 sheet 用 {@link MultiSheetExportDefinition}，
 * 统计报表用 {@link StatisticsReportExportHandler}。编码在三种场景之间不能重复，启动时检查。
 *
 * <p>这里只负责查找和分发，不包含任何分页循环。
 */
@Component
public class ExportDefinitionRegistry {

    private final Map<String, ExportScene> scenes = new HashMap<String, ExportScene>();
    private final Map<String, MultiSheetExportDefinition<?>> multiSheet = new HashMap<String, MultiSheetExportDefinition<?>>();
    private final Map<String, StatisticsReportExportHandler<?, ?>> statistics =
            new HashMap<String, StatisticsReportExportHandler<?, ?>>();
    private final ExportHandlerRegistry singleSheetRegistry;

    public ExportDefinitionRegistry(ExportHandlerRegistry singleSheetRegistry,
                                    List<PagedExportHandler<?, ?>> singleSheetHandlers,
                                    List<MultiSheetExportDefinition<?>> multiSheetDefinitions,
                                    List<StatisticsReportExportHandler<?, ?>> statisticsHandlers) {
        this.singleSheetRegistry = singleSheetRegistry;
        if (singleSheetHandlers != null) {
            for (PagedExportHandler<?, ?> handler : singleSheetHandlers) {
                register(handler.code(), ExportScene.SINGLE_SHEET);
            }
        }
        if (multiSheetDefinitions != null) {
            for (MultiSheetExportDefinition<?> definition : multiSheetDefinitions) {
                register(definition.code(), ExportScene.MULTI_SHEET);
                multiSheet.put(definition.code(), definition);
            }
        }
        if (statisticsHandlers != null) {
            for (StatisticsReportExportHandler<?, ?> handler : statisticsHandlers) {
                register(handler.code(), ExportScene.STATISTICS_REPORT);
                statistics.put(handler.code(), handler);
            }
        }
    }

    private void register(String code, ExportScene scene) {
        if (code == null || code.trim().isEmpty()) {
            throw new IllegalStateException("导出编码不能为空: " + scene);
        }
        ExportScene existing = scenes.get(code);
        if (existing != null) {
            throw new IllegalStateException("导出编码重复: " + code + " 同时属于 " + existing + " 和 " + scene);
        }
        scenes.put(code, scene);
    }

    public ExportScene sceneOf(String code) {
        ExportScene scene = code == null ? null : scenes.get(code);
        if (scene == null) {
            throw new IllegalArgumentException("未注册的导出类型: " + code);
        }
        return scene;
    }

    /**
     * 该导出编码期望的查询参数类型。
     */
    public Class<?> queryTypeOf(String code) {
        ExportScene scene = sceneOf(code);
        if (scene == ExportScene.MULTI_SHEET) {
            return multiSheet.get(code).queryType();
        }
        if (scene == ExportScene.STATISTICS_REPORT) {
            return statistics.get(code).queryType();
        }
        return singleSheetRegistry.require(code).queryType();
    }

    public MultiSheetExportDefinition<?> requireMultiSheet(String code) {
        MultiSheetExportDefinition<?> definition = multiSheet.get(code);
        if (definition == null) {
            throw new IllegalArgumentException("未注册的多 sheet 导出类型: " + code);
        }
        return definition;
    }

    public StatisticsReportExportHandler<?, ?> requireStatistics(String code) {
        StatisticsReportExportHandler<?, ?> handler = statistics.get(code);
        if (handler == null) {
            throw new IllegalArgumentException("未注册的统计报表导出类型: " + code);
        }
        return handler;
    }
}
