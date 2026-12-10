package com.example.excelexport.domain.export;

import java.util.List;

/**
 * 多 sheet 导出里的一个 sheet。每个 sheet 有自己的 sheet 名、行类型、查询（由提交的查询参数 {@code Q} 决定），
 * 以及自己的 {@link #count(Object)} 和 {@link #fetchPage(Object, int, int)}。
 *
 * <p>和单 sheet 的 {@link PagedExportHandler} 形状相近，但故意不继承它：
 * 实现类如果实现了 PagedExportHandler，会被单 sheet 的注册表当成一种独立导出收集进去。
 *
 * @param <Q> 提交导出时的查询参数
 * @param <R> 这个 sheet 的导出行，带 {@code @ExcelProperty} 表头
 */
public interface ExportSheet<Q, R> {

    String sheetName();

    Class<R> rowType();

    /**
     * 这个 sheet 的总条数（明细行数）。
     */
    long count(Q query);

    /**
     * 只查这个 sheet 的一页。调用方写完这一页就丢掉引用。
     */
    List<R> fetchPage(Q query, int pageNo, int pageSize);
}
