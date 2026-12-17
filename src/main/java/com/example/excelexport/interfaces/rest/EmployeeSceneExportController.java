package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.export.DepartmentStatisticsReportHandler;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import com.example.excelexport.application.export.EmployeeStatusMultiSheetExportDefinition;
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
 * 另外两种导出场景的提交入口。编码和单 sheet 的 {@code company-employee} 分开：
 * <ul>
 *   <li>{@code POST /api/employees/exports/status-sheets}：多 sheet，「在职员工」「离职员工」</li>
 *   <li>{@code POST /api/employees/exports/department-report}：统计报表，按部门分组</li>
 * </ul>
 * 进度和下载沿用 {@code GET /api/exports/{taskId}} 和 {@code GET /api/exports/{taskId}/download}。
 * 三个提交入口都必须登录（JWT），任务绑定提交用户，只能查询/下载自己的任务。
 */
@RestController
@RequestMapping("/api/employees/exports")
public class EmployeeSceneExportController {

    private final ExportApplicationService exportApplicationService;

    public EmployeeSceneExportController(ExportApplicationService exportApplicationService) {
        this.exportApplicationService = exportApplicationService;
    }

    @PostMapping("/status-sheets")
    public ExportTaskResponse submitStatusSheets(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(exportApplicationService.submit(
                requireUserId(currentUser), EmployeeStatusMultiSheetExportDefinition.CODE, toQuery(request)));
    }

    @PostMapping("/department-report")
    public ExportTaskResponse submitDepartmentReport(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(exportApplicationService.submit(
                requireUserId(currentUser), DepartmentStatisticsReportHandler.CODE, toQuery(request)));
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
