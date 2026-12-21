package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.workflow.ActorRole;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ExpertConsultationTest {

    private static Decision approvedAdviceDecision(String consultationId) {
        return Decision.pending(
                        "D-1",
                        Decision.Type.EXPERT_ADVICE,
                        "批准采纳专家建议",
                        "用户确认范围可接受",
                        Set.of("F-1"),
                        consultationId,
                        ArtifactFixtures.NOW)
                .approve(ActorRole.PRODUCT_DECISION_MAKER, "product-owner", ArtifactFixtures.LATER);
    }

    @Test
    void createdConsultationIsPending() {
        ExpertConsultation consultation = ArtifactFixtures.consultation("C-1", false);

        assertThat(consultation.disposition()).isEqualTo(ExpertConsultation.Disposition.PENDING);
        assertThat(consultation.dispositionReason()).isNull();
        assertThat(consultation.history()).hasSize(1);
        assertThat(consultation.trigger().isAutomatic()).isTrue();
        assertThat(consultation.relatedRequirementIds()).containsExactly("F-1");
        assertThat(consultation.relatedSectionKeys()).containsExactly("functional_requirements");
        assertThat(consultation.createdAt()).isEqualTo(ArtifactFixtures.NOW);
    }

    @Test
    void adoptWithoutNewDecision() {
        ExpertConsultation adopted = ArtifactFixtures.consultation("C-1", false).adopt("与冻结需求一致", ArtifactFixtures.LATER);

        assertThat(adopted.disposition()).isEqualTo(ExpertConsultation.Disposition.ADOPTED);
        assertThat(adopted.dispositionReason()).isEqualTo("与冻结需求一致");
        assertThat(adopted.history()).hasSize(2);
        assertThat(adopted.createdAt()).isEqualTo(ArtifactFixtures.NOW);
    }

    @Test
    void adviceIntroducingNewDecisionCannotBeAdoptedDirectly() {
        ExpertConsultation consultation = ArtifactFixtures.consultation("C-1", true);

        assertThatThrownBy(() -> consultation.adopt("直接采纳", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("必须先有用户决策");
    }

    @Test
    void adoptWithApprovedUserDecision() {
        ExpertConsultation consultation = ArtifactFixtures.consultation("C-1", true)
                .needsUserDecision("涉及新增功能", ArtifactFixtures.LATER);

        ExpertConsultation adopted = consultation.adoptWithDecision(
                approvedAdviceDecision("C-1"), "用户已批准", ArtifactFixtures.LATER);

        assertThat(adopted.disposition()).isEqualTo(ExpertConsultation.Disposition.ADOPTED);
        assertThat(adopted.history()).hasSize(3);
        assertThat(adopted.history().get(1).disposition())
                .isEqualTo(ExpertConsultation.Disposition.NEEDS_USER_DECISION);
    }

    @Test
    void adoptWithDecisionValidatesTheDecision() {
        ExpertConsultation consultation = ArtifactFixtures.consultation("C-1", true);
        Decision pending = Decision.pending(
                "D-2", Decision.Type.EXPERT_ADVICE, "待批准", "理由", Set.of(), "C-1", ArtifactFixtures.NOW);
        Decision wrongType = Decision.pending(
                        "D-3", Decision.Type.SCOPE_ADDITION, "范围", "理由", Set.of(), "C-1", ArtifactFixtures.NOW)
                .approve(ActorRole.PRODUCT_DECISION_MAKER, "product-owner", ArtifactFixtures.LATER);

        assertThatThrownBy(() -> consultation.adoptWithDecision(pending, "未批准", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> consultation.adoptWithDecision(wrongType, "类型不符", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> consultation.adoptWithDecision(approvedAdviceDecision("C-2"), "咨询不符", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> consultation.adoptWithDecision(null, "空决策", ArtifactFixtures.LATER))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ArtifactFixtures.consultation("C-2", false)
                .adoptWithDecision(approvedAdviceDecision("C-2"), "不需要决策", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectRequiresReason() {
        ExpertConsultation rejected = ArtifactFixtures.consultation("C-1", true).reject("与冻结需求冲突", ArtifactFixtures.LATER);

        assertThat(rejected.disposition()).isEqualTo(ExpertConsultation.Disposition.REJECTED_WITH_REASON);
        assertThatThrownBy(() -> ArtifactFixtures.consultation("C-2", false).reject(" ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactFixtures.consultation("C-2", false).needsUserDecision(null, ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void dispositionIsFinalOnceDecided() {
        ExpertConsultation adopted = ArtifactFixtures.consultation("C-1", false).adopt("采纳", ArtifactFixtures.LATER);
        ExpertConsultation rejected = ArtifactFixtures.consultation("C-2", false).reject("不采纳", ArtifactFixtures.LATER);

        assertThatThrownBy(() -> adopted.reject("改为不采纳", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> rejected.needsUserDecision("再议", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> ExpertConsultation.create(
                " ", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, "主题", "问题", "建议", null, null,
                null, null, false, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ExpertConsultation.create(
                "C-1", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, " ", "问题", "建议", null, null,
                null, null, false, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ExpertConsultation.create(
                "C-1", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, "主题", " ", "建议", null, null,
                null, null, false, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ExpertConsultation.create(
                "C-1", null, "主题", "问题", "建议", null, null, null, null, false, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ExpertConsultation(
                "C-1", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, "主题", "问题", "建议", null, null,
                Set.of(), Set.of(), false, List.of(), ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExpertConsultation(
                "C-1", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, "主题", "问题", "建议", null, null,
                Set.of(), Set.of(), false,
                List.of(new ExpertConsultation.DispositionEntry(
                        ExpertConsultation.Disposition.ADOPTED, null, ArtifactFixtures.NOW)),
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void adviceMayBeEmptyWhilePending() {
        ExpertConsultation consultation = ExpertConsultation.create(
                "C-1", io.throughline.workflow.ConsultationTrigger.ON_DEMAND, "主题", "问题", "", null, null,
                null, null, false, ArtifactFixtures.NOW);

        assertThat(consultation.advice()).isEmpty();
        assertThat(consultation.relatedRequirementIds()).isEmpty();
        assertThat(consultation.relatedSectionKeys()).isEmpty();
    }
}