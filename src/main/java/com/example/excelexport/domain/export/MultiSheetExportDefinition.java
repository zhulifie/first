package com.example.excelexport.domain.export;

import java.util.List;

/**
 * 一种多 sheet 导出：一个导出编码、一个查询参数类型、一个文件名前缀，以及按顺序排列的多个 sheet。
 * 由 {@code MultiSheetStreamingExcelExporter} 执行。
 *
 * @param <Q> 提交导出时的查询参数，所有 sheet 共用这一份参数，各自决定怎么过滤
 */
public interface MultiSheetExportDefinition<Q> {

    /**
     * 全局唯一，不能和单 sheet、统计报表的导出编码重复。
     */
    String code();

    Class<Q> queryType();

    /**
     * 文件名前缀，不含目录和扩展名。
     */
    String fileNamePrefix();

    /**
     * 按写出顺序排列的 sheet。不能为空。
     */
    List<? extends ExportSheet<Q, ?>> sheets();
}
