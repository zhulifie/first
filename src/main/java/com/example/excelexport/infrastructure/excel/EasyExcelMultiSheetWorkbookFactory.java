package com.example.excelexport.infrastructure.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbook;
import com.example.excelexport.domain.export.MultiSheetExcelWorkbookFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 多 sheet 用的工作簿工厂。工作簿级别不绑定行类型（{@code EasyExcel.write(out)}），
 * 每个 sheet 在 {@code startSheet} 时用自己的行类型设置表头，所以同一个文件里不同 sheet 可以有不同的列。
 * 仍然是 SXSSF 流式写出（{@code inMemory(false)}）。
 *
 * <p>单 sheet 导出继续使用 {@link EasyExcelDocumentWriterFactory}，这里不改它。
 */
@Component
public class EasyExcelMultiSheetWorkbookFactory implements MultiSheetExcelWorkbookFactory {

    @Override
    public MultiSheetExcelWorkbook open(Path file) {
        OutputStream out;
        try {
            out = Files.newOutputStream(file);
        } catch (IOException ex) {
            throw new UncheckedIOException("创建 Excel 文件失败: " + file, ex);
        }
        try {
            ExcelWriter writer = EasyExcel.write(out)
                    .autoCloseStream(Boolean.TRUE)
                    .excelType(ExcelTypeEnum.XLSX)
                    .inMemory(Boolean.FALSE)
                    .build();
            return new EasyExcelMultiSheetWorkbook(writer);
        } catch (RuntimeException ex) {
            try {
                out.close();
            } catch (IOException closeEx) {
                ex.addSuppressed(closeEx);
            }
            throw ex;
        }
    }
}
