package io.throughline.artifact;

import io.throughline.workflow.ConsultationTrigger;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * 专家咨询记录（技术方案 §7.4、§11.4）。
 *
 * <p>专家意见是建议，不是事实源。处置只有三种：已采纳、未采纳并说明原因、需要用户决定，
 * 且所有处置都保留在记录中。涉及新增功能、规则变化、范围变化或关键假设的意见，必须先有用户决策才能采纳。
 */
public record ExpertConsultation(
        String consultationId,
        ConsultationTrigger trigger,
        String topic,
        String question,
        String advice,
        String rationale,
        String risks,
        Set<String> relatedRequirementIds,
        Set<String> relatedSectionKeys,
        boolean introducesNewDecision,
        List<DispositionEntry> history,
        Instant createdAt) {

    public enum Disposition {
        PENDING,
        ADOPTED,
        REJECTED_WITH_REASON,
        NEEDS_USER_DECISION
    }

    /**
     * 一次处置记录。
     *
     * @param disposition 处置结果
     * @param reason      处置原因
     * @param at          处置时间
     */
    public record DispositionEntry(Disposition disposition, String reason, Instant at) {

        public DispositionEntry {
            Objects.requireNonNull(disposition, "disposition");
            Objects.requireNonNull(at, "at");
        }
    }

    public ExpertConsultation {
        Texts.requireText(consultationId, "consultationId");
        Objects.requireNonNull(trigger, "trigger");
        Texts.requireText(topic, "topic");
        Texts.requireText(question, "question");
        Objects.requireNonNull(advice, "advice");
        relatedRequirementIds = relatedRequirementIds == null ? Set.of() : Set.copyOf(relatedRequirementIds);
        relatedSectionKeys = relatedSectionKeys == null ? Set.of() : Set.copyOf(relatedSectionKeys);
        history = List.copyOf(Objects.requireNonNull(history, "history"));
        if (history.isEmpty() || history.get(0).disposition() != Disposition.PENDING) {
            throw new IllegalArgumentException("咨询记录必须以 PENDING 处置开始");
        }
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static ExpertConsultation create(
            String consultationId,
            ConsultationTrigger trigger,
            String topic,
            String question,
            String advice,
            String rationale,
            String risks,
            Set<String> relatedRequirementIds,
            Set<String> relatedSectionKeys,
            boolean introducesNewDecision,
            Instant now) {
        List<DispositionEntry> history = new ArrayList<>();
        history.add(new DispositionEntry(Disposition.PENDING, null, now));
        return new ExpertConsultation(
                consultationId, trigger, topic, question, advice, rationale, risks,
                relatedRequirementIds, relatedSectionKeys, introducesNewDecision, history, now);
    }

    public Disposition disposition() {
        return history.get(history.size() - 1).disposition();
    }

    public String dispositionReason() {
        return history.get(history.size() - 1).reason();
    }

    /** 采纳建议；涉及新决策的意见不能直接采纳。 */
    public ExpertConsultation adopt(String reason, Instant now) {
        if (introducesNewDecision) {
            throw new IllegalStateException("涉及新增功能、规则变化、范围变化或关键假设的意见，必须先有用户决策才能采纳");
        }
        return withDisposition(Disposition.ADOPTED, reason, now);
    }

    /** 依据已批准的用户决策采纳建议。 */
    public ExpertConsultation adoptWithDecision(Decision decision, String reason, Instant now) {
        Objects.requireNonNull(decision, "decision");
        if (!introducesNewDecision) {
            throw new IllegalStateException("不涉及新决策的意见不需要用户决策");
        }
        if (!decision.isApproved()) {
            throw new IllegalStateException("用户决策尚未批准");
        }
        if (decision.type() != Decision.Type.EXPERT_ADVICE
                || !consultationId.equals(decision.relatedConsultationId())) {
            throw new IllegalStateException("决策与本次咨询不匹配");
        }
        return withDisposition(Disposition.ADOPTED, reason, now);
    }

    /** 不采纳并说明原因。 */
    public ExpertConsultation reject(String reason, Instant now) {
        Texts.requireText(reason, "reason");
        return withDisposition(Disposition.REJECTED_WITH_REASON, reason, now);
    }

    /** 需要用户决定。 */
    public ExpertConsultation needsUserDecision(String reason, Instant now) {
        Texts.requireText(reason, "reason");
        return withDisposition(Disposition.NEEDS_USER_DECISION, reason, now);
    }

    private ExpertConsultation withDisposition(Disposition disposition, String reason, Instant now) {
        if (disposition() != Disposition.PENDING && disposition() != Disposition.NEEDS_USER_DECISION) {
            throw new IllegalStateException("咨询已处置为 " + disposition() + "，不能再变更");
        }
        List<DispositionEntry> updated = new ArrayList<>(history);
        updated.add(new DispositionEntry(disposition, reason, Objects.requireNonNull(now, "now")));
        return new ExpertConsultation(
                consultationId, trigger, topic, question, advice, rationale, risks,
                relatedRequirementIds, relatedSectionKeys, introducesNewDecision, updated, createdAt);
    }
}