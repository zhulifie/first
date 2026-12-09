package com.example.excelexport.application.event;

import org.springframework.context.ApplicationEvent;

/**
 * 一次导出已经入队。监听器在自定义线程池上异步处理它。
 * 应用服务只发布这个事件，不自己把任务丢进线程池。
 */
public class ExportRequestedEvent extends ApplicationEvent {

    private final String taskId;
    private final String exportCode;
    private final Object query;

    public ExportRequestedEvent(Object source, String taskId, String exportCode, Object query) {
        super(source);
        this.taskId = taskId;
        this.exportCode = exportCode;
        this.query = query;
    }

    public String getTaskId() {
        return taskId;
    }

    public String getExportCode() {
        return exportCode;
    }

    public Object getQuery() {
        return query;
    }
}
