package io.throughline.external;

import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditEntry;
import io.throughline.application.security.AuditRecorder;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 半自动交接的导入用例：校验输入摘要、记录操作人与时间，并写入审计（技术方案 §11.3、§15）。
 */
public final class HandoffService {

    private static final String ACTION_IMPORT = "HANDOFF_IMPORT";

    private final HandoffStore store;
    private final AuditRecorder audit;

    public HandoffService(HandoffStore store, AuditRecorder audit) {
        this.store = Objects.requireNonNull(store, "store");
        this.audit = Objects.requireNonNull(audit, "audit");
    }

    /** 导出交接包（幂等）。 */
    public HandoffPackage export(ExternalAgentRequest request, String instructions, Instant now) {
        return store.export(request, instructions, now);
    }

    /** 按编号读取交接包。 */
    public Optional<HandoffPackage> findPackage(String packageId) {
        return store.findPackage(packageId);
    }

    /** 查询是否已有人工导入结果。 */
    public Optional<ImportedHandoff> findImported(String idempotencyKey) {
        return store.findImported(idempotencyKey);
    }

    /** 人工导入结果并留审计。 */
    public ImportedHandoff importResult(String packageId, String payload, Actor actor, Instant now) {
        Objects.requireNonNull(actor, "actor");
        ImportedHandoff imported = store.importResult(packageId, payload, actor.actorId(), now);
        audit.record(new AuditEntry(
                importedPackageProjectId(imported),
                importedPackageWorkflowId(imported),
                ACTION_IMPORT,
                actor.actorId(),
                actor.role(),
                imported.inputDigest(),
                imported.idempotencyKey(),
                now));
        return imported;
    }

    private String importedPackageProjectId(ImportedHandoff imported) {
        return packageOf(imported).projectId();
    }

    private UUID importedPackageWorkflowId(ImportedHandoff imported) {
        return packageOf(imported).workflowId();
    }

    private HandoffPackage packageOf(ImportedHandoff imported) {
        return store.findPackage(imported.packageId())
                .orElseThrow(() -> new IllegalStateException("交接包不存在：" + imported.packageId()));
    }
}
