package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.export.EmployeePagedExportHandler;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.example.excelexport.application.service.ExportApplicationService;
import com.example.excelexport.domain.auth.AuthenticatedUser;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.interfaces.assembler.ExportTaskAssembler;
import com.example.excelexport.interfaces.dto.EmployeeExportRequest;
import com.example.excelexport.interfaces.dto.ExportTaskResponse;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 员工导出的提交入口。进度和下载在通用的 {@link ExportTaskController}。
 */
@RestController
@RequestMapping("/api/employees/exports")
public class EmployeeExportController {

    private final ExportApplicationService exportApplicationService;

    public EmployeeExportController(ExportApplicationService exportApplicationService) {
        this.exportApplicationService = exportApplicationService;
    }

    @PostMapping
    public ExportTaskResponse submit(@AuthenticationPrincipal AuthenticatedUser currentUser,
                                     @RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(
                exportApplicationService.submit(requireUserId(currentUser), EmployeePagedExportHandler.CODE, toQuery(request)));
    }

    private static EmployeeExportQuery toQuery(EmployeeExportRequest request) {
        if (request == null) {
            return EmployeeExportQuery.empty();
        }
        return new EmployeeExportQuery(
                request.getName(),
                request.getDepartment(),
                request.getPosition(),
                request.getGender(),
                request.getStatus());
    }

    private static Long requireUserId(AuthenticatedUser currentUser) {
        if (currentUser == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "未登录或登录已过期");
        }
        return currentUser.getId();
    }
}
