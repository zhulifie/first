package com.example.excelexport.domain.export;

/**
 * 进度 = 已处理行数 * 100 / 总行数，只取整数百分比，写入阶段封顶 99%。
 * 总行数为 0 时不除零，返回 0；100% 只在任务成功收尾时出现，
 * 避免用户看到“100% 但还没完成/随后又失败”。
 */
public final class ExportProgress {

    private ExportProgress() {
    }

    public static int percent(long processed, long total) {
        if (total <= 0L || processed <= 0L) {
            return 0;
        }
        if (processed >= total) {
            return 99;
        }
        return Math.min(99, (int) ((processed * 100L) / total));
    }
}
