package com.example.excelexport.infrastructure.storage;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class LocalFileStorageTest {

    @TempDir
    Path tempDir;

    @Test
    public void keepsFileLocallyAndRejectsPathsOutsideTheDirectory() throws Exception {
        LocalFileStorage storage = new LocalFileStorage(tempDir.toString());
        Path file = storage.allocate("company-employee.xlsx");
        Files.write(file, new byte[]{1, 2, 3});

        String stored = storage.complete(file);

        assertEquals(file.toAbsolutePath().normalize().toString(), stored);
        assertTrue(Files.exists(storage.resolve(stored)));
        assertThrows(IllegalArgumentException.class, () -> storage.allocate("../evil.xlsx"));
        assertThrows(IllegalArgumentException.class, () -> storage.resolve("/etc/passwd"));

        storage.deleteQuietly(file);
        assertFalse(Files.exists(file));
    }

    @Test
    public void ossClassIsPseudoCodeAndNotASpringBean() {
        assertNull(AliyunOssFileStoragePseudoCode.class.getAnnotation(Component.class));
        AliyunOssFileStoragePseudoCode pseudo = new AliyunOssFileStoragePseudoCode();
        assertThrows(UnsupportedOperationException.class,
                () -> pseudo.complete(tempDir.resolve("a.xlsx")));
    }

    @Test
    public void roundTripBytesStayOnDisk() throws Exception {
        LocalFileStorage storage = new LocalFileStorage(tempDir.resolve("nested").toString());
        Path file = storage.allocate("a.xlsx");
        byte[] body = "hello".getBytes(StandardCharsets.UTF_8);
        Files.write(file, body);
        Path resolved = storage.resolve(storage.complete(file));
        assertEquals("hello", new String(Files.readAllBytes(resolved), StandardCharsets.UTF_8));
    }
}
