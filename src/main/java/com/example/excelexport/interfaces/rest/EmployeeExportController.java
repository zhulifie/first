package com.example.excelexport.interfaces.rest;

import com.example.excelexport.application.export.EmployeePagedExportHandler;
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
    public ExportTaskResponse submit(@RequestBody(required = false) EmployeeExportRequest request) {
        return ExportTaskAssembler.toResponse(
                exportApplicationService.submit(EmployeePagedExportHandler.CODE, toQuery(request)));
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
