package com.example.excelexport.domain.export;

import java.nio.file.Path;

/**
 * 按行类型打开一个流式工作簿。EasyExcel 的具体调用留在基础设施层。
 */
public interface ExcelDocumentWriterFactory {

    ExcelDocumentWriter open(Path file, Class<?> rowType, String sheetName);
}
