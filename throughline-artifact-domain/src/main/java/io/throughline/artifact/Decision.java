package io.throughline.artifact;

import io.throughline.workflow.ActorRole;
import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * 用户决策：对需求、范围、争议或风险的明确决定（技术方案 §5.1、§15）。
 *
 * <p>基线变更、范围新增和风险接受属于高权限动作，只能由产品决策人决定。
 */
public record Decision(
        String decisionId,
        Type type,
        String summary,
        String rationale,
        Set<String> relatedRequirementIds,
        String relatedConsultationId,
        Status status,
        String decidedBy,
        ActorRole decidedByRole,
        Instant createdAt,
        Instant decidedAt) {

    public enum Type {
        BASELINE_CHANGE,
        SCOPE_ADDITION,
        DISPUTE_RULING,
        RISK_ACCEPTANCE,
        EXPERT_ADVICE,
        OPEN_ITEM_ACCEPTANCE
    }

    public enum Status {
        PENDING,
        APPROVED,
        REJECTED
    }

    public Decision {
        Texts.requireText(decisionId, "decisionId");
        Objects.requireNonNull(type, "type");
        Texts.requireText(summary, "summary");
        relatedRequirementIds = relatedRequirementIds == null ? Set.of() : Set.copyOf(relatedRequirementIds);
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
        if (status != Status.PENDING) {
            Texts.requireText(decidedBy, "decidedBy");
            Objects.requireNonNull(decidedByRole, "decidedByRole");
            Objects.requireNonNull(decidedAt, "decidedAt");
        }
    }

    public static Decision pending(
            String decisionId,
            Type type,
            String summary,
            String rationale,
            Set<String> relatedRequirementIds,
            String relatedConsultationId,
            Instant now) {
        return new Decision(
                decisionId, type, summary, rationale, relatedRequirementIds, relatedConsultationId,
                Status.PENDING, null, null, now, null);
    }

    public Decision approve(ActorRole role, String by, Instant now) {
        return decide(Status.APPROVED, role, by, now);
    }

    public Decision reject(ActorRole role, String by, Instant now) {
        return decide(Status.REJECTED, role, by, now);
    }

    public boolean isApproved() {
        return status == Status.APPROVED;
    }

    /** 是否属于高权限决策。 */
    public boolean isHighPrivilege() {
        return type == Type.BASELINE_CHANGE || type == Type.SCOPE_ADDITION || type == Type.RISK_ACCEPTANCE;
    }

    private Decision decide(Status newStatus, ActorRole role, String by, Instant now) {
        if (status != Status.PENDING) {
            throw new IllegalStateException("决策已确定，当前状态：" + status);
        }
        Objects.requireNonNull(role, "role");
        Texts.requireText(by, "by");
        Objects.requireNonNull(now, "now");
        if (isHighPrivilege() && role != ActorRole.PRODUCT_DECISION_MAKER) {
            throw new IllegalArgumentException(type + " 只能由产品决策人决定");
        }
        return new Decision(
                decisionId, type, summary, rationale, relatedRequirementIds, relatedConsultationId,
                newStatus, by, role, createdAt, now);
    }
}