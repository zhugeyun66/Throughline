package io.throughline.persistence.workflow;

import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowSnapshot;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * 工作流实例实体与领域聚合之间的映射。
 */
@Component
public class WorkflowInstanceMapper {

    public WorkflowInstance toDomain(WorkflowInstanceEntity entity) {
        return WorkflowInstance.rehydrate(new WorkflowSnapshot(
                entity.getId(),
                entity.getProjectId(),
                entity.getTemplateVersion(),
                WorkflowState.valueOf(entity.getState()),
                entity.getVersion(),
                entity.getAutoRevisionRounds(),
                entity.getAutoConsultations(),
                entity.getOnDemandConsultations(),
                entity.getDraftFixAttempts(),
                entity.getRevisionFixAttempts(),
                entity.getAutomaticFailureRetries(),
                entity.getBoundBaselineVersion(),
                entity.getFailedFromState() == null ? null : WorkflowState.valueOf(entity.getFailedFromState()),
                entity.getFailureCode(),
                entity.getFailureMessage(),
                entity.getCancelReason(),
                entity.getExportedPrdVersion(),
                entity.getLastIdempotencyKey(),
                entity.getLastEventSequence()));
    }

    public WorkflowInstanceEntity toNewEntity(WorkflowInstance instance, Instant now) {
        WorkflowSnapshot snapshot = instance.snapshot();
        WorkflowInstanceEntity entity =
                new WorkflowInstanceEntity(snapshot.id(), snapshot.projectId(), snapshot.templateVersion(), now);
        applyTo(entity, instance, now);
        return entity;
    }

    public void applyTo(WorkflowInstanceEntity entity, WorkflowInstance instance, Instant now) {
        WorkflowSnapshot snapshot = instance.snapshot();
        entity.applySnapshot(
                snapshot.state().name(),
                snapshot.version(),
                snapshot.autoRevisionRounds(),
                snapshot.autoConsultations(),
                snapshot.onDemandConsultations(),
                snapshot.draftFixAttempts(),
                snapshot.revisionFixAttempts(),
                snapshot.automaticFailureRetries(),
                snapshot.boundBaselineVersion(),
                snapshot.failedFromState() == null ? null : snapshot.failedFromState().name(),
                snapshot.failureCode(),
                snapshot.failureMessage(),
                snapshot.cancelReason(),
                snapshot.exportedPrdVersion(),
                snapshot.lastIdempotencyKey(),
                snapshot.lastEventSequence());
        entity.setUpdatedAt(now);
    }

    public UUID idOf(WorkflowInstance instance) {
        return instance.id();
    }
}