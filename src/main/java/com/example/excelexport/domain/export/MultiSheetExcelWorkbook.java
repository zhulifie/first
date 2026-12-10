package com.example.excelexport.domain.export;

import java.io.Closeable;
import java.util.List;

/**
 * 一个可以放多个 sheet 的流式工作簿。{@link #startSheet(int, String, Class)} 切换到新 sheet，
 * 之后的 {@link #write(List)} 都追加到这个 sheet。每个 sheet 按自己的行类型生成表头。
 */
public interface MultiSheetExcelWorkbook extends Closeable {

    /**
     * 新建一个 sheet 并把它设为当前 sheet。sheetNo 从 0 开始递增。
     * 即使之后没有调用 write，关闭工作簿时这个 sheet 也会带着表头出现在文件里。
     */
    void startSheet(int sheetNo, String sheetName, Class<?> rowType);

    /**
     * 向当前 sheet 追加一页。
     */
    void write(List<?> rows);

    @Override
    void close();
}
