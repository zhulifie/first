package com.example.excelexport.infrastructure.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.support.ExcelTypeEnum;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.example.excelexport.domain.export.ExcelDocumentWriter;
import com.example.excelexport.domain.export.ExcelDocumentWriterFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 使用 EasyExcel 默认的 SXSSF 流式写出，不调用 {@code inMemory(true)}，工作簿不会把全部行留在堆里。
 */
@Component
public class EasyExcelDocumentWriterFactory implements ExcelDocumentWriterFactory {

    @Override
    public ExcelDocumentWriter open(Path file, Class<?> rowType, String sheetName) {
        OutputStream out;
        try {
            out = Files.newOutputStream(file);
        } catch (IOException ex) {
            throw new UncheckedIOException("创建 Excel 文件失败: " + file, ex);
        }
        try {
            ExcelWriter writer = EasyExcel.write(out, rowType)
                    .autoCloseStream(Boolean.TRUE)
                    .excelType(ExcelTypeEnum.XLSX)
                    .inMemory(Boolean.FALSE)
                    .build();
            WriteSheet sheet = EasyExcel.writerSheet(0, sheetName).head(rowType).build();
            return new EasyExcelDocumentWriter(writer, sheet);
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
