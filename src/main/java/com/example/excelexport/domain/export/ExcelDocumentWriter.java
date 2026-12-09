package com.example.excelexport.domain.export;

import java.io.Closeable;
import java.util.List;

/**
 * 已经打开的工作簿。每次 {@link #write(List)} 只接收一页，实现方应追加而不是重写整个文件。
 */
public interface ExcelDocumentWriter extends Closeable {

    void write(List<?> rows);

    @Override
    void close();
}
