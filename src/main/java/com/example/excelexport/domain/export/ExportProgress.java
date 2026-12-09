package com.example.excelexport.domain.export;

/**
 * 进度 = 已处理行数 * 100 / 总行数，只取整数百分比。
 * 总行数为 0 时不除零，返回 0；调用方在成功收尾时再把进度写成 100。
 */
public final class ExportProgress {

    private ExportProgress() {
    }

    public static int percent(long processed, long total) {
        if (total <= 0L || processed <= 0L) {
            return 0;
        }
        if (processed >= total) {
            return 100;
        }
        return (int) ((processed * 100L) / total);
    }
}
