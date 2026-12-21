package io.throughline.workflow;

import java.util.UUID;

/**
 * 工作流实例的持久化快照，用于服务重启或切换 Worker 后重建聚合状态（技术方案 §12）。
 *
 * <p>循环计数与版本号都在快照中，重启后仍能正确执行轮次上限。模板版本在创建时快照，整个流程内不可变。
 */
public record WorkflowSnapshot(
        UUID id,
        String projectId,
        String templateVersion,
        WorkflowState state,
        long version,
        int autoRevisionRounds,
        int autoConsultations,
        int onDemandConsultations,
        int draftFixAttempts,
        int revisionFixAttempts,
        int automaticFailureRetries,
        String boundBaselineVersion,
        WorkflowState failedFromState,
        String failureCode,
        String failureMessage,
        String cancelReason,
        String exportedPrdVersion,
        String lastIdempotencyKey,
        long lastEventSequence) {

    public WorkflowSnapshot {
        if (version < 0 || lastEventSequence < 0) {
            throw new IllegalArgumentException("版本号与事件序号不能为负数");
        }
        if (autoRevisionRounds < 0
                || autoConsultations < 0
                || onDemandConsultations < 0
                || draftFixAttempts < 0
                || revisionFixAttempts < 0
                || automaticFailureRetries < 0) {
            throw new IllegalArgumentException("循环计数不能为负数");
        }
    }
}