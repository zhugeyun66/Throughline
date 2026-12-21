package io.throughline.persistence.workflow;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import java.time.Instant;
import java.util.UUID;

/**
 * 工作流实例表映射。领域聚合不依赖 JPA，状态与计数通过 {@link WorkflowInstanceMapper} 同步。
 *
 * <p>{@code version} 是领域乐观锁版本（命令携带的期望版本）；{@code rowVersion} 是数据库行版本，
 * 防止并发写入覆盖。
 */
@Entity
@Table(name = "workflow_instance", schema = "throughline")
public class WorkflowInstanceEntity {

    @Id
    private UUID id;

    @Column(name = "project_id", nullable = false)
    private String projectId;

    @Column(name = "template_version", nullable = false)
    private String templateVersion;

    @Column(nullable = false)
    private String state;

    @Column(nullable = false)
    private long version;

    @Version
    @Column(name = "row_version", nullable = false)
    private long rowVersion;

    @Column(name = "auto_revision_rounds", nullable = false)
    private int autoRevisionRounds;

    @Column(name = "auto_consultations", nullable = false)
    private int autoConsultations;

    @Column(name = "on_demand_consultations", nullable = false)
    private int onDemandConsultations;

    @Column(name = "draft_fix_attempts", nullable = false)
    private int draftFixAttempts;

    @Column(name = "revision_fix_attempts", nullable = false)
    private int revisionFixAttempts;

    @Column(name = "automatic_failure_retries", nullable = false)
    private int automaticFailureRetries;

    @Column(name = "bound_baseline_version")
    private String boundBaselineVersion;

    @Column(name = "failed_from_state")
    private String failedFromState;

    @Column(name = "failure_code")
    private String failureCode;

    @Column(name = "failure_message")
    private String failureMessage;

    @Column(name = "cancel_reason")
    private String cancelReason;

    @Column(name = "exported_prd_version")
    private String exportedPrdVersion;

    @Column(name = "last_idempotency_key")
    private String lastIdempotencyKey;

    @Column(name = "last_event_sequence", nullable = false)
    private long lastEventSequence;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected WorkflowInstanceEntity() {
    }

    public WorkflowInstanceEntity(UUID id, String projectId, String templateVersion, Instant createdAt) {
        this.id = id;
        this.projectId = projectId;
        this.templateVersion = templateVersion;
        this.createdAt = createdAt;
        this.updatedAt = createdAt;
    }

    public UUID getId() {
        return id;
    }

    public String getProjectId() {
        return projectId;
    }

    public String getTemplateVersion() {
        return templateVersion;
    }

    public long getRowVersion() {
        return rowVersion;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    // 以下字段由映射器同步

    void applySnapshot(
            String state,
            long version,
            int autoRevisionRounds,
            int autoConsultations,
            int onDemandConsultations,
            int draftFixAttempts,
            int revisionFixAttempts,
            int automaticFailureRetries,
            String boundBaselineVersion,
            String failedFromState,
            String failureCode,
            String failureMessage,
            String cancelReason,
            String exportedPrdVersion,
            String lastIdempotencyKey,
            long lastEventSequence) {
        this.state = state;
        this.version = version;
        this.autoRevisionRounds = autoRevisionRounds;
        this.autoConsultations = autoConsultations;
        this.onDemandConsultations = onDemandConsultations;
        this.draftFixAttempts = draftFixAttempts;
        this.revisionFixAttempts = revisionFixAttempts;
        this.automaticFailureRetries = automaticFailureRetries;
        this.boundBaselineVersion = boundBaselineVersion;
        this.failedFromState = failedFromState;
        this.failureCode = failureCode;
        this.failureMessage = failureMessage;
        this.cancelReason = cancelReason;
        this.exportedPrdVersion = exportedPrdVersion;
        this.lastIdempotencyKey = lastIdempotencyKey;
        this.lastEventSequence = lastEventSequence;
    }

    String getState() {
        return state;
    }

    long getVersion() {
        return version;
    }

    int getAutoRevisionRounds() {
        return autoRevisionRounds;
    }

    int getAutoConsultations() {
        return autoConsultations;
    }

    int getOnDemandConsultations() {
        return onDemandConsultations;
    }

    int getDraftFixAttempts() {
        return draftFixAttempts;
    }

    int getRevisionFixAttempts() {
        return revisionFixAttempts;
    }

    int getAutomaticFailureRetries() {
        return automaticFailureRetries;
    }

    String getBoundBaselineVersion() {
        return boundBaselineVersion;
    }

    String getFailedFromState() {
        return failedFromState;
    }

    String getFailureCode() {
        return failureCode;
    }

    String getFailureMessage() {
        return failureMessage;
    }

    String getCancelReason() {
        return cancelReason;
    }

    String getExportedPrdVersion() {
        return exportedPrdVersion;
    }

    String getLastIdempotencyKey() {
        return lastIdempotencyKey;
    }

    long getLastEventSequence() {
        return lastEventSequence;
    }
}