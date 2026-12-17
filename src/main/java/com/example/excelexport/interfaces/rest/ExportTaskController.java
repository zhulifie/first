package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.service.ExportApplicationService;
import com.example.excelexport.domain.auth.AuthenticatedUser;
import com.example.excelexport.domain.task.ExportFileMissingException;
import com.example.excelexport.interfaces.assembler.ExportTaskAssembler;
import com.example.excelexport.interfaces.dto.ExportTaskResponse;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.nio.file.Path;

/**
 * 任意导出类型共用的进度查询和下载。必须登录且只能查自己的任务，别人的统一 404。
 * 只有状态为 SUCCESS 时才能下载。
 */
@RestController
@RequestMapping("/api/exports")
public class ExportTaskController {

    private static final MediaType XLSX = MediaType.parseMediaType(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final ExportApplicationService exportApplicationService;

    public ExportTaskController(ExportApplicationService exportApplicationService) {
        this.exportApplicationService = exportApplicationService;
    }

    @GetMapping("/{taskId}")
    public ExportTaskResponse progress(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                       @PathVariable("taskId") String taskId) {
        return ExportTaskAssembler.toResponse(exportApplicationService.requireTask(taskId, requireUserId(currentUser)));
    }

    @GetMapping("/{taskId}/download")
    public ResponseEntity<Resource> download(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                             @PathVariable("taskId") String taskId) {
        Path path = exportApplicationService.requireDownloadableFile(taskId, requireUserId(currentUser));
        FileSystemResource resource = new FileSystemResource(path.toFile());
        long length;
        try {
            length = resource.contentLength();
        } catch (IOException ex) {
            throw new ExportFileMissingException(taskId);
        }
        String filename = path.getFileName() == null ? "export.xlsx" : path.getFileName().toString();
        return ResponseEntity.ok()
                .contentType(XLSX)
                .contentLength(length)
                .header(HttpHeaders.CACHE_CONTROL, "no-store")
                .header(HttpHeaders.CONTENT_DISPOSITION, contentDisposition(filename))
                .body(resource);
    }

    private static String contentDisposition(String asciiName) {
        String encoded;
        try {
            encoded = URLEncoder.encode("公司员工.xlsx", "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException ex) {
            throw new IllegalStateException(ex);
        }
        return "attachment; filename=\"" + asciiName + "\"; filename*=UTF-8''" + encoded;
    }

    private static Long requireUserId(AuthenticatedUser currentUser) {
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "未登录或登录已过期");
        }
        return currentUser.getId();
    }
}
