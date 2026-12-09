package com.example.excelexport.application.export;

import com.example.excelexport.domain.export.PagedExportHandler;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 按导出编码找到对应的 {@link PagedExportHandler}。新增导出只要再注册一个处理器。
 */
@Component
public class ExportHandlerRegistry {

    private final Map<String, PagedExportHandler<?, ?>> handlers;

    public ExportHandlerRegistry(List<PagedExportHandler<?, ?>> handlers) {
        Map<String, PagedExportHandler<?, ?>> mapped = new LinkedHashMap<String, PagedExportHandler<?, ?>>();
        if (handlers != null) {
            for (PagedExportHandler<?, ?> handler : handlers) {
                String code = handler.code();
                if (code == null || code.trim().isEmpty()) {
                    throw new IllegalStateException("导出处理器编码不能为空: " + handler.getClass().getName());
                }
                if (mapped.containsKey(code)) {
                    throw new IllegalStateException("导出处理器编码重复: " + code);
                }
                mapped.put(code, handler);
            }
        }
        this.handlers = Collections.unmodifiableMap(mapped);
    }

    @SuppressWarnings("unchecked")
    public <Q, R> PagedExportHandler<Q, R> require(String code) {
        PagedExportHandler<?, ?> handler = handlers.get(code);
        if (handler == null) {
            throw new IllegalArgumentException("未注册的导出类型: " + code);
        }
        return (PagedExportHandler<Q, R>) handler;
    }
}
