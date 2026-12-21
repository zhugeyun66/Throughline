package io.throughline.artifact;

import io.throughline.workflow.ActorRole;
import io.throughline.workflow.ConsultationTrigger;
import java.time.Instant;
import java.util.List;
import java.util.Set;

/**
 * 测试夹具：构造条目、基线、评审问题、决策等。
 */
final class ArtifactFixtures {

    static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    static final Instant LATER = NOW.plusSeconds(60);

    private ArtifactFixtures() {
    }

    static ArtifactVersion req(int major, int minor) {
        return ArtifactVersion.of(ArtifactType.REQUIREMENT_BASELINE, major, minor);
    }

    static ArtifactVersion prd(int major, int minor) {
        return ArtifactVersion.of(ArtifactType.PRD, major, minor);
    }

    static RequirementItem scope(String id) {
        return RequirementItem.confirmed(id, RequirementItem.Kind.SCOPE, "本期范围：" + id);
    }

    static RequirementItem nonGoal(String id) {
        return RequirementItem.confirmed(id, RequirementItem.Kind.NON_GOAL, "非目标：" + id);
    }

    static RequirementItem functional(String id) {
        return RequirementItem.functional(
                id,
                "功能：" + id,
                RequirementItem.Source.USER_CONFIRMED,
                new RequirementItem.AcceptanceCriterion("可验证的验收条件", true, false));
    }

    static RequirementItem blockingQuestion(String id) {
        return RequirementItem.openQuestion(
                id, RequirementItem.Kind.BUSINESS_RULE, "待确认：" + id, RequirementItem.Source.AGENT_INFERRED, true);
    }

    static RequirementItem openQuestion(String id) {
        return RequirementItem.openQuestion(
                id, RequirementItem.Kind.BUSINESS_RULE, "待确认：" + id, RequirementItem.Source.AGENT_INFERRED, false);
    }

    static List<RequirementItem> freezableItems() {
        return List.of(scope("S-1"), nonGoal("N-1"), functional("F-1"));
    }

    static RequirementBaseline freezableCandidate() {
        return RequirementBaseline.candidate(req(1, 0), freezableItems(), NOW);
    }

    static RequirementBaseline frozenBaseline() {
        return RequirementBaseline.frozen(req(1, 0), freezableItems(), NOW);
    }

    static ReviewFinding finding(String id, ReviewFinding.Severity severity, ReviewFinding.Type type) {
        return ReviewFinding.open(id, type, severity, Set.of("F-1"), "PRD §3.2 段落", "问题说明", "修订建议", NOW);
    }

    static Decision approvedOpenItemAcceptance(String decisionId, String requirementItemId) {
        return Decision.pending(
                        decisionId,
                        Decision.Type.OPEN_ITEM_ACCEPTANCE,
                        "接受未决事项不阻塞交付",
                        "已评估风险",
                        Set.of(requirementItemId),
                        null,
                        NOW)
                .approve(ActorRole.PRODUCT_DECISION_MAKER, "product-owner", LATER);
    }

    static ExpertConsultation consultation(String id, boolean introducesNewDecision) {
        return ExpertConsultation.create(
                id,
                ConsultationTrigger.PRE_DRAFT,
                "起草前会诊",
                "核心流程是否完整？",
                "建议补充异常分支",
                "历史项目经验",
                "范围可能扩大",
                Set.of("F-1"),
                Set.of("functional_requirements"),
                introducesNewDecision,
                NOW);
    }
}