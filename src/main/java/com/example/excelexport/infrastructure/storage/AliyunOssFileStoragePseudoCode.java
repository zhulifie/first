package com.example.excelexport.infrastructure.storage;

import com.example.excelexport.domain.storage.FileStorage;

import java.nio.file.Path;

/**
 * 伪代码，不是可用的阿里云 OSS 实现。
 *
 * <p>本类故意不加 {@code @Component} 或 {@code @Service}，Spring 不会创建它，也不会连接 OSS。
 * 工程里也没有引入 OSS SDK。当前真正注册的实现是 {@link LocalFileStorage}。
 * 以后如果要上传，应另写一个真实的 {@link FileStorage} 并只保留那一个 Bean；不要把本类直接标成组件。
 */
public final class AliyunOssFileStoragePseudoCode implements FileStorage {

    @Override
    public Path allocate(String fileName) {
        // 伪代码：先在本地临时目录分配文件，导出引擎仍按页写入这个临时文件。
        // Path temp = Files.createTempFile("export-", ".xlsx");
        // return temp;
        throw unsupported();
    }

    @Override
    public String complete(Path writtenFile) {
        // ===== 伪代码开始：上传到阿里云 OSS（不能运行，没有真实 SDK，也没有密钥） =====
        // String endpoint = "https://oss-cn-hangzhou.aliyuncs.com";
        // String accessKeyId = "<AccessKeyId>";
        // String accessKeySecret = "<AccessKeySecret>";
        // String bucket = "<bucket-name>";
        // String objectKey = "export/" + writtenFile.getFileName();
        //
        // OSS client = new OSSClientBuilder().build(endpoint, accessKeyId, accessKeySecret);
        // try {
        //     client.putObject(bucket, objectKey, writtenFile.toFile());
        // } finally {
        //     client.shutdown();
        // }
        // Files.deleteIfExists(writtenFile);
        // return objectKey;
        // 下载接口届时不应再按本地路径打开文件，而应根据 objectKey 生成有时效的签名 URL。
        // ===== 伪代码结束 =====
        throw unsupported();
    }

    @Override
    public Path resolve(String storagePath) {
        // 伪代码：对象存储返回的是对象键，不是本机路径。这里不应把 objectKey 当成磁盘路径。
        throw unsupported();
    }

    @Override
    public void deleteQuietly(Path file) {
        // 伪代码：导出失败时删除本地临时文件；如果已经上传，再按对象键删除 OSS 对象。
        throw unsupported();
    }

    private static UnsupportedOperationException unsupported() {
        return new UnsupportedOperationException(
                "阿里云 OSS 上传仅为伪代码，当前使用 LocalFileStorage 将文件保存在本地磁盘");
    }
}
