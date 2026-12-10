package com.example.excelexport.domain.export;

import java.util.List;

/**
 * 一种统计报表导出：SQL 里有 GROUP BY、SUM、COUNT 等分组聚合。
 * 分页的单位是分组之后的一行（例如一个部门一行），不是原始明细行。
 * 由 {@code StatisticsReportExcelExporter} 执行。
 *
 * <p>实现要求：
 * <ul>
 *   <li>{@link #count(Object)} 统计分组后的行数，用手写子查询，例如
 *       {@code SELECT COUNT(*) FROM (SELECT department FROM ... GROUP BY department) t}，
 *       不要依赖 MyBatis-Plus 分页插件对 GROUP BY 自动生成的 count。</li>
 *   <li>{@link #fetchPage(Object, int, int)} 在 GROUP BY 之后按能唯一确定一组的字段排序，再 LIMIT 取一页；
 *       用分页插件时关掉它自带的 count：{@code new Page<>(pageNo, pageSize, false)}。</li>
 *   <li>不要先查出全部明细再在内存里分组。</li>
 * </ul>
 *
 * @param <Q> 查询参数
 * @param <R> 报表的一行，例如 部门 / 人数 / 薪资合计
 */
public interface StatisticsReportExportHandler<Q, R> {

    /**
     * 全局唯一，不能和单 sheet、多 sheet 的导出编码重复。
     */
    String code();

    Class<Q> queryType();

    Class<R> rowType();

    String sheetName();

    String fileNamePrefix();

    /**
     * 分组之后的行数。
     */
    long count(Q query);

    /**
     * 分组之后结果集的一页。
     */
    List<R> fetchPage(Q query, int pageNo, int pageSize);
}
