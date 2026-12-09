package com.example.excelexport.infrastructure.excel;

import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.example.excelexport.domain.export.ExcelDocumentWriter;

import java.util.List;

/**
 * 对一个已经打开的 EasyExcel {@link ExcelWriter} 连续追加各页。
 */
final class EasyExcelDocumentWriter implements ExcelDocumentWriter {

    private final ExcelWriter writer;
    private final WriteSheet sheet;
    private boolean closed;

    EasyExcelDocumentWriter(ExcelWriter writer, WriteSheet sheet) {
        this.writer = writer;
        this.sheet = sheet;
    }

    @Override
    public void write(List<?> rows) {
        if (closed) {
            throw new IllegalStateException("Excel 已经关闭");
        }
        writer.write(rows, sheet);
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        writer.finish();
    }
}
