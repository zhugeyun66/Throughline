package io.throughline.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.contract.ExpertConsultationResult;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.FakeAgentScript;
import io.throughline.application.fake.ScriptedReply;
import io.throughline.application.support.Json;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.UnauthorizedTransitionException;
import io.throughline.workflow.WorkflowState;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 专家意见引出用户决策：建议不是事实源，必须由用户决定后才能采纳（技术方案 §2.5、§11.4）。
 */
class UserDecisionPathTest {

    private final ClosedLoopFixture fixture = new ClosedLoopFixture(scriptWithDecision());

    @Test
    void expertAdviceIntroducingDecisionWaitsForUser() {
        UUID workflowId = fixture.startAndClarify();
        fixture.requirementCommands.confirmBaseline(
                workflowId, ActorRole.PRODUCT_DECISION_MAKER, "confirm-1", ClosedLoopFixture.NOW);
        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_DECISION);
        List<Decision> pending = fixture.decisionCommands.pendingDecisions(workflowId);
        assertThat(pending).singleElement().satisfies(decision -> {
            assertThat(decision.type()).isEqualTo(Decision.Type.EXPERT_ADVICE);
            assertThat(decision.relatedConsultationId()).isNotBlank();
        });
        assertThat(fixture.store.consultations(ClosedLoopFixture.PROJECT_ID))
                .singleElement()
                .satisfies(consultation ->
                        assertThat(consultation.disposition()).isEqualTo(ExpertConsultation.Disposition.NEEDS_USER_DECISION));
    }

    @Test
    void approvingDecisionWithoutPrdReturnsToRequirementClarifying() {
        UUID workflowId = reachUserDecision();
        String decisionId = fixture.decisionCommands.pendingDecisions(workflowId).get(0).decisionId();

        fixture.decisionCommands.decide(
                workflowId, decisionId, true, ActorRole.PRODUCT_DECISION_MAKER, "owner", "decide-1", ClosedLoopFixture.NOW);
        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
        assertThat(fixture.store.consultations(ClosedLoopFixture.PROJECT_ID))
                .singleElement()
                .satisfies(consultation ->
                        assertThat(consultation.disposition()).isEqualTo(ExpertConsultation.Disposition.ADOPTED));
        assertThat(fixture.store.decisions(ClosedLoopFixture.PROJECT_ID))
                .singleElement()
                .satisfies(decision -> assertThat(decision.status()).isEqualTo(Decision.Status.APPROVED));
    }

    @Test
    void rejectingDecisionDoesNotAdoptAdvice() {
        UUID workflowId = reachUserDecision();
        String decisionId = fixture.decisionCommands.pendingDecisions(workflowId).get(0).decisionId();

        fixture.decisionCommands.decide(
                workflowId, decisionId, false, ActorRole.PRODUCT_DECISION_MAKER, "owner", "decide-1", ClosedLoopFixture.NOW);

        assertThat(fixture.store.consultations(ClosedLoopFixture.PROJECT_ID))
                .singleElement()
                .satisfies(consultation -> assertThat(consultation.disposition())
                        .isEqualTo(ExpertConsultation.Disposition.NEEDS_USER_DECISION));
        assertThat(fixture.store.decisions(ClosedLoopFixture.PROJECT_ID))
                .singleElement()
                .satisfies(decision -> assertThat(decision.status()).isEqualTo(Decision.Status.REJECTED));
    }

    @Test
    void decisionRequiresDecisionMaker() {
        UUID workflowId = reachUserDecision();
        String decisionId = fixture.decisionCommands.pendingDecisions(workflowId).get(0).decisionId();

        assertThatThrownBy(() -> fixture.decisionCommands.decide(
                        workflowId, decisionId, true, ActorRole.PROJECT_MEMBER, "member", "decide-1", ClosedLoopFixture.NOW))
                .isInstanceOf(UnauthorizedTransitionException.class);
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_DECISION);
    }

    @Test
    void unknownDecisionIsRejected() {
        UUID workflowId = reachUserDecision();

        assertThatThrownBy(() -> fixture.decisionCommands.decide(
                        workflowId, "DEC-unknown", true, ActorRole.PRODUCT_DECISION_MAKER, "owner", "decide-1",
                        ClosedLoopFixture.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private UUID reachUserDecision() {
        UUID workflowId = fixture.startAndClarify();
        fixture.requirementCommands.confirmBaseline(
                workflowId, ActorRole.PRODUCT_DECISION_MAKER, "confirm-1", ClosedLoopFixture.NOW);
        fixture.store.drain(fixture.executor);
        return workflowId;
    }

    private static FakeAgentScript scriptWithDecision() {
        ExpertConsultationResult withDecision = new ExpertConsultationResult(
                "1.0.0",
                "起草前会诊",
                "建议新增账号锁定规则",
                "安全合规要求",
                "范围扩大",
                List.of(ClosedLoopScript.FUNCTIONAL_ID),
                List.of("functional_requirements"),
                true,
                new ExpertConsultationResult.DecisionRequest(
                        "是否新增账号锁定规则", "安全合规要求", List.of(ClosedLoopScript.FUNCTIONAL_ID)));
        return FakeAgentScript.of(List.of(
                new FakeAgentScript.Entry(
                        AgentRun.Role.REQUIREMENT_ANALYST,
                        "requirement-analysis",
                        List.of(
                                ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisWithQuestion())),
                                ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisReady())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRODUCT_EXPERT,
                        "expert-consultation",
                        List.of(ScriptedReply.json(Json.toJson(withDecision))))));
    }
}
