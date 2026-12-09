package com.example.excelexport.infrastructure.storage;

import com.example.excelexport.domain.storage.FileStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 当前生效的文件实现：Excel 写在本地目录，{@link #complete(Path)} 不上传，只返回绝对路径。
 * 对象存储的上传写法见 {@link AliyunOssFileStoragePseudoCode}，那是伪代码，不会被容器加载。
 */
@Component
public class LocalFileStorage implements FileStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalFileStorage.class);

    private final Path root;

    public LocalFileStorage(@Value("${export.file-dir:./data/export}") String fileDir) {
        this.root = Paths.get(fileDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(this.root);
        } catch (IOException ex) {
            throw new UncheckedIOException("创建导出目录失败: " + this.root, ex);
        }
    }

    @Override
    public Path allocate(String fileName) {
        String cleaned = fileName == null ? "" : fileName.trim();
        if (cleaned.isEmpty() || cleaned.contains("/") || cleaned.contains("\\") || cleaned.contains("..")) {
            throw new IllegalArgumentException("非法导出文件名");
        }
        Path target = root.resolve(cleaned).normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("非法导出文件名");
        }
        return target;
    }

    @Override
    public String complete(Path writtenFile) {
        Path target = writtenFile.toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("导出文件不在导出目录内");
        }
        if (!Files.isRegularFile(target)) {
            throw new IllegalStateException("导出文件不存在: " + target);
        }
        // 本地实现到这里结束：文件留在 export.file-dir，任务记录绝对路径。
        return target.toString();
    }

    @Override
    public Path resolve(String storagePath) {
        if (storagePath == null || storagePath.trim().isEmpty()) {
            throw new IllegalArgumentException("文件路径为空");
        }
        Path target = Paths.get(storagePath).toAbsolutePath().normalize();
        if (!target.startsWith(root)) {
            throw new IllegalArgumentException("文件不在导出目录内");
        }
        return target;
    }

    @Override
    public void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ex) {
            log.warn("删除未完成的导出文件失败: {}", file, ex);
        }
    }
}
