package com.example.excelexport.domain.storage;

import java.nio.file.Path;

/**
 * 导出文件的保存端口。本地实现把文件留在磁盘上；对象存储实现应在
 * {@link #complete(Path)} 里上传并返回对象键。
 *
 * <p>阿里云 OSS 的上传步骤只写了伪代码，见
 * infrastructure 层的 {@code AliyunOssFileStoragePseudoCode}，那个类不是 Spring Bean。
 */
public interface FileStorage {

    /**
     * 在可写位置准备一个新文件路径。调用方负责把 Excel 流式写入该路径。
     */
    Path allocate(String fileName);

    /**
     * 文件已经写完。返回要记到任务上的定位符：本地实现返回绝对路径，上传实现可返回对象键。
     */
    String complete(Path writtenFile);

    /**
     * 按任务上保存的定位符找到可下载的本地文件。
     */
    Path resolve(String storagePath);

    /**
     * 导出失败时删掉半成品。删不掉只记日志，不改变任务的失败状态。
     */
    void deleteQuietly(Path file);
}
