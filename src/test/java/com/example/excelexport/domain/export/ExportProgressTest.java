package com.example.excelexport.domain.export;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

public class ExportProgressTest {

    @Test
    public void percentIsProcessedRowsOverTotal() {
        assertEquals(0, ExportProgress.percent(0, 0));
        assertEquals(0, ExportProgress.percent(0, 60));
        assertEquals(33, ExportProgress.percent(20, 60));
        assertEquals(66, ExportProgress.percent(40, 60));
        assertEquals(99, ExportProgress.percent(60, 60)); // 写入阶段封顶 99，成功后才 100
        assertEquals(99, ExportProgress.percent(61, 60));
        assertEquals(40, ExportProgress.percent(10, 25));
        assertEquals(80, ExportProgress.percent(20, 25));
    }
}
