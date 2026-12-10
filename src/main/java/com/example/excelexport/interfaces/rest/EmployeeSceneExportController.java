package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.export.DepartmentStatisticsReportHandler;
import com.example.excelexport.application.export.EmployeeStatusMultiSheetExportDefinition;
import com.example.excelexport.application.service.ExportApplicationService;
import com.example.excelexport.domain.employee.EmployeeExportQuery;
import com.example.excelexport.interfaces.assembler.ExportTaskAssembler;
import com.example.excelexport.interfaces.dto.EmployeeExportRequest;
import com.example.excelexport.interfaces.dto.ExportTaskResponse;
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
 * 本项目没有登录鉴权，这两个入口和单 sheet 一样直接提交。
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
            @RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(exportApplicationService.submit(
                EmployeeStatusMultiSheetExportDefinition.CODE, toQuery(request)));
    }

    @PostMapping("/department-report")
    public ExportTaskResponse submitDepartmentReport(
            @RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(exportApplicationService.submit(
                DepartmentStatisticsReportHandler.CODE, toQuery(request)));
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
}
