package com.example.excelexport.infrastructure.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbook;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

/**
 * 多 sheet 工作簿：持有一个 EasyExcel {@link ExcelWriter}，每次 {@link #startSheet} 新建一个
 * 带自己表头的 {@link WriteSheet}，后续 write 写到这个 sheet。
 *
 * <p>EasyExcel 只在调用 write 时才真正创建 sheet。某个 sheet 建了却一次都没 write（例如调用方出错），
 * 关闭时补写一个空列表，保证文件里有这个 sheet 和它的表头。
 */
final class EasyExcelMultiSheetWorkbook implements MultiSheetExcelWorkbook {

    private static final Logger log = LoggerFactory.getLogger(EasyExcelMultiSheetWorkbook.class);

    private final ExcelWriter writer;
    private final List<PendingSheet> sheets = new ArrayList<PendingSheet>();
    private PendingSheet current;
    private boolean closed;

    EasyExcelMultiSheetWorkbook(ExcelWriter writer) {
        this.writer = writer;
    }

    @Override
    public void startSheet(int sheetNo, String sheetName, Class<?> rowType) {
        ensureOpen();
        WriteSheet sheet = EasyExcel.writerSheet(sheetNo, sheetName).head(rowType).build();
        current = new PendingSheet(sheet);
        sheets.add(current);
    }

    @Override
    public void write(List<?> rows) {
        ensureOpen();
        if (current == null) {
            throw new IllegalStateException("还没有调用 startSheet，不能写入");
        }
        writer.write(rows == null ? new ArrayList<Object>() : rows, current.writeSheet);
        current.written = true;
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        try {
            for (PendingSheet sheet : sheets) {
                if (!sheet.written) {
                    writer.write(new ArrayList<Object>(), sheet.writeSheet);
                    sheet.written = true;
                }
            }
        } finally {
            // 补写表头失败也要 finish，否则底层流和 SXSSF 临时文件会泄漏。
            writer.finish();
        }
        log.debug("多 sheet 工作簿已关闭, sheets={}", sheets.size());
    }

    private void ensureOpen() {
        if (closed) {
            throw new IllegalStateException("Excel 已经关闭");
        }
    }

    private static final class PendingSheet {
        private final WriteSheet writeSheet;
        private boolean written;

        private PendingSheet(WriteSheet writeSheet) {
            this.writeSheet = writeSheet;
        }
    }
}
