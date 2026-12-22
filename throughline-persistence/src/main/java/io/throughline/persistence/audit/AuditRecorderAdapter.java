package io.throughline.persistence.audit;

import io.throughline.application.security.AuditEntry;
import io.throughline.application.security.AuditRecorder;
import org.springframework.stereotype.Component;

/**
 * 审计端口的持久化实现：基线冻结、风险接受与最终导出等高权限动作留痕。
 */
@Component
public class AuditRecorderAdapter implements AuditRecorder {

    private final AuditLogRepository repository;

    public AuditRecorderAdapter(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Override
    public void record(AuditEntry entry) {
        repository.append(entry);
    }
}
