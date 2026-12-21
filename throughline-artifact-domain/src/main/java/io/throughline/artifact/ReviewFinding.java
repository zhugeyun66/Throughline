package io.throughline.artifact;

import java.time.Instant;
import java.util.Objects;
import java.util.Set;

/**
 * 评审问题（技术方案 §7.6）。
 *
 * <p>问题必须能定位到需求和 PRD 段落；BLOCKER 与 MAJOR 必须带可核对的依据，不能只表达主观偏好。
 * 评审员只写评审报告，不修改 PRD。
 */
public record ReviewFinding(
        String findingId,
        Type type,
        Severity severity,
        Set<String> relatedRequirementIds,
        String prdEvidence,
        String description,
        String suggestion,
        Status status,
        String resolution,
        Instant createdAt,
        Instant updatedAt) {

    public enum Severity {
        /** 严重缺失、范围失真、关键矛盾或不可实施，必须处理。 */
        BLOCKER,
        /** 明显歧义、重要遗漏或高返工风险，原则上必须处理。 */
        MAJOR,
        /** 不影响主体方案，但建议修订。 */
        MINOR,
        /** 可选优化。 */
        SUGGESTION
    }

    public enum Type {
        MISSING_COVERAGE,
        SCOPE_CREEP,
        INCONSISTENCY,
        AMBIGUITY,
        UNTESTABLE,
        UNIMPLEMENTABLE,
        MISSING_EXCEPTION,
        PERMISSION_DATA,
        DEPENDENCY,
        NON_FUNCTIONAL,
        OTHER
    }

    public enum Status {
        OPEN,
        ACCEPTED_FOR_REVISION,
        DISPUTED,
        ESCALATED_TO_USER,
        RESOLVED,
        WITHDRAWN
    }

    public ReviewFinding {
        Texts.requireText(findingId, "findingId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(severity, "severity");
        relatedRequirementIds = relatedRequirementIds == null ? Set.of() : Set.copyOf(relatedRequirementIds);
        Texts.requireText(description, "description");
        Objects.requireNonNull(status, "status");
        if (requiresEvidence(severity) && (prdEvidence == null || prdEvidence.isBlank())) {
            throw new IllegalArgumentException(severity + " 级别问题必须提供可核对的 PRD 依据");
        }
        if (status == Status.RESOLVED) {
            Texts.requireText(resolution, "resolution");
        }
        Objects.requireNonNull(createdAt, "createdAt");
        Objects.requireNonNull(updatedAt, "updatedAt");
    }

    public static ReviewFinding open(
            String findingId,
            Type type,
            Severity severity,
            Set<String> relatedRequirementIds,
            String prdEvidence,
            String description,
            String suggestion,
            Instant now) {
        return new ReviewFinding(
                findingId, type, severity, relatedRequirementIds, prdEvidence, description, suggestion,
                Status.OPEN, null, now, now);
    }

    /** BLOCKER 与 MAJOR 必须带依据。 */
    public boolean requiresEvidence() {
        return requiresEvidence(severity);
    }

    private static boolean requiresEvidence(Severity severity) {
        return severity == Severity.BLOCKER || severity == Severity.MAJOR;
    }

    /** 是否阻塞验收：未关闭的 BLOCKER 与 MAJOR（技术方案 §7.8）。 */
    public boolean blocksAcceptance() {
        return requiresEvidence() && isOpen();
    }

    public boolean isOpen() {
        return status != Status.RESOLVED && status != Status.WITHDRAWN;
    }

    /** 作者接受问题，进入修订。 */
    public ReviewFinding acceptForRevision(Instant now) {
        requireOpen();
        return withStatus(Status.ACCEPTED_FOR_REVISION, resolution, now);
    }

    /** 作者提交证据申辩。 */
    public ReviewFinding dispute(String evidence, Instant now) {
        requireOpen();
        Texts.requireText(evidence, "evidence");
        return withStatus(Status.DISPUTED, evidence, now);
    }

    /** 涉及产品取舍，升级为用户决策。 */
    public ReviewFinding escalate(Instant now) {
        requireOpen();
        return withStatus(Status.ESCALATED_TO_USER, resolution, now);
    }

    /** 复查确认问题已关闭。 */
    public ReviewFinding resolve(String resolution, Instant now) {
        requireOpen();
        Texts.requireText(resolution, "resolution");
        return withStatus(Status.RESOLVED, resolution, now);
    }

    /** 评审员撤回意见。 */
    public ReviewFinding withdraw(String reason, Instant now) {
        requireOpen();
        Texts.requireText(reason, "reason");
        return withStatus(Status.WITHDRAWN, reason, now);
    }

    private void requireOpen() {
        if (!isOpen()) {
            throw new IllegalStateException("问题已关闭，当前状态：" + status);
        }
    }

    private ReviewFinding withStatus(Status newStatus, String newResolution, Instant now) {
        return new ReviewFinding(
                findingId, type, severity, relatedRequirementIds, prdEvidence, description, suggestion,
                newStatus, newResolution, createdAt, Objects.requireNonNull(now, "now"));
    }
}