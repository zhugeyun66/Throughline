package io.throughline.application.security;

/**
 * 审计记录端口：基线冻结、风险接受与最终导出等高权限动作必须留痕（技术方案 §15）。
 */
@FunctionalInterface
public interface AuditRecorder {

    void record(AuditEntry entry);
}
