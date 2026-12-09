package com.example.excelexport.domain.export;

import java.util.List;

/**
 * 一种导出要接上的全部业务差异：查询参数类型 {@code Q} 和导出行类型 {@code R}。
 * 分页循环、进度、写 Excel、保存文件、任务状态都不在这里。
 *
 * @param <Q> 查询参数，例如 {@code EmployeeExportQuery}
 * @param <R> 导出行，例如带列表头注解的 {@code EmployeeExcelRow}
 */
public interface PagedExportHandler<Q, R> {

    /**
     * 全局唯一，提交任务和事件都用这个编码找到处理器。
     */
    String code();

    Class<Q> queryType();

    Class<R> rowType();

    String sheetName();

    /**
     * 文件名前缀，不含目录和扩展名。
     */
    String fileNamePrefix();

    long count(Q query);

    /**
     * 只查一页并返回新的列表。不要把全表装进字段，调用方写完这一页就会丢掉引用。
     */
    List<R> fetchPage(Q query, int pageNo, int pageSize);
}
