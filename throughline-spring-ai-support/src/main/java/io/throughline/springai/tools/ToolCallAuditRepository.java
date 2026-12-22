package io.throughline.springai.tools;

/**
 * 工具调用审计存储端口。
 */
@FunctionalInterface
public interface ToolCallAuditRepository {

    /** 写入一条调用审计（成功与拒绝都记录）。 */
    void record(ToolCallAudit audit);
}
