package com.example.excelexport.domain.export;

import java.nio.file.Path;

/**
 * 打开一个可以切换 sheet 的流式工作簿。和单 sheet 的 {@link ExcelDocumentWriterFactory} 分开，
 * 单 sheet 路径不经过这里。
 */
public interface MultiSheetExcelWorkbookFactory {

    MultiSheetExcelWorkbook open(Path file);
}
