package io.throughline.persistence.audit;

import io.throughline.application.security.AuditEntry;
import io.throughline.application.security.AuditQueryPort;
import io.throughline.application.security.AuditRecorder;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 审计端口的持久化实现：基线冻结、风险接受与最终导出等高权限动作留痕。
 */
@Component
public class AuditRecorderAdapter implements AuditRecorder, AuditQueryPort {

    private final AuditLogRepository repository;

    public AuditRecorderAdapter(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Override
    public void record(AuditEntry entry) {
        repository.append(entry);
    }

    @Override
    @Transactional(readOnly = true)
    public List<AuditEntry> findByProject(String projectId) {
        return repository.findByProject(projectId);
    }
}
