package com.example.excelexport.domain.export;

/**
 * 导出场景。提交入口决定编码，监听器按编码查到场景，再调用对应的公共导出方法：
 * <ul>
 *   <li>{@link #SINGLE_SHEET}：{@code StreamingExcelExporter#execute}</li>
 *   <li>{@link #MULTI_SHEET}：{@code MultiSheetStreamingExcelExporter#execute}</li>
 *   <li>{@link #STATISTICS_REPORT}：{@code StatisticsReportExcelExporter#execute}</li>
 * </ul>
 */
public enum ExportScene {
    SINGLE_SHEET,
    MULTI_SHEET,
    STATISTICS_REPORT
}
