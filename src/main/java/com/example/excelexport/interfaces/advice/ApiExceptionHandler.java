package com.example.excelexport.interfaces.advice;

import com.example.excelexport.domain.task.ExportFileMissingException;
import com.example.excelexport.domain.task.ExportNotReadyException;
import com.example.excelexport.domain.task.ExportTaskNotFoundException;
import com.example.excelexport.interfaces.dto.ApiErrorResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(ExportTaskNotFoundException.class)
    public ResponseEntity<ApiErrorResponse> notFound(ExportTaskNotFoundException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(ExportFileMissingException.class)
    public ResponseEntity<ApiErrorResponse> fileMissing(ExportFileMissingException ex) {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ApiErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(ExportNotReadyException.class)
    public ResponseEntity<ApiErrorResponse> notReady(ExportNotReadyException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(new ApiErrorResponse(ex.getMessage()));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<ApiErrorResponse> badRequest(IllegalArgumentException ex) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(new ApiErrorResponse(ex.getMessage()));
    }
}
