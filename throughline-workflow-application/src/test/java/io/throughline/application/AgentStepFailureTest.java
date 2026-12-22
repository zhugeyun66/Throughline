package io.throughline.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.contract.PrdDraftResult;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.FakeAgentScript;
import io.throughline.application.fake.ScriptedReply;
import io.throughline.application.step.AgentStepFailedException;
import io.throughline.application.support.Json;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowState;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 契约不合格、超时与结构返工上限：只影响当前步骤，不推进工作流（技术方案 §5.3、§7.5）。
 */
class AgentStepFailureTest {

    private static final TemplateVersion TEMPLATE = StandardPrdTemplate.publish(ClosedLoopFixture.NOW);

    @Test
    void invalidContractIsRetriedAndOnlyThenAdvances() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST,
                "requirement-analysis",
                List.of(
                        ScriptedReply.json("{\"contractVersion\":\"1.0.0\",\"summary\":\"缺少字段\"}"),
                        ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisWithQuestion()))))));
        ClosedLoopFixture fixture = new ClosedLoopFixture(script);

        UUID workflowId = fixture.startWorkflow();
        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(fixture.agents.invocationsOf(AgentRun.Role.REQUIREMENT_ANALYST)).hasSize(2);
        assertThat(fixture.store.agentRuns()).singleElement()
                .satisfies(run -> assertThat(run.status()).isEqualTo(AgentRun.Status.SUCCEEDED));
    }

    @Test
    void persistentContractViolationDoesNotAdvanceWorkflow() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST,
                "requirement-analysis",
                List.of(ScriptedReply.json("{\"contractVersion\":\"1.0.0\"}")))));
        ClosedLoopFixture fixture = new ClosedLoopFixture(script);
        UUID workflowId = fixture.startWorkflow();

        assertThatThrownBy(() -> fixture.store.drain(fixture.executor))
                .isInstanceOf(AgentStepFailedException.class)
                .satisfies(thrown -> assertThat(((AgentStepFailedException) thrown).violations()).isNotEmpty());

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(fixture.store.baselines(ClosedLoopFixture.PROJECT_ID)).isEmpty();
        assertThat(fixture.store.agentRuns()).singleElement()
                .satisfies(run -> assertThat(run.status()).isEqualTo(AgentRun.Status.FAILED));
    }

    @Test
    void timeoutIsRetriedThenSucceeds() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST,
                "requirement-analysis",
                List.of(
                        ScriptedReply.timeout("模拟超时"),
                        ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisWithQuestion()))))));
        ClosedLoopFixture fixture = new ClosedLoopFixture(script);

        UUID workflowId = fixture.startWorkflow();
        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(fixture.agents.invocationsOf(AgentRun.Role.REQUIREMENT_ANALYST)).hasSize(2);
    }

    @Test
    void cancelledCallIsNotRetried() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST,
                "requirement-analysis",
                List.of(ScriptedReply.cancelled("用户取消")))));
        ClosedLoopFixture fixture = new ClosedLoopFixture(script);
        UUID workflowId = fixture.startWorkflow();

        assertThatThrownBy(() -> fixture.store.drain(fixture.executor))
                .isInstanceOf(AgentStepFailedException.class);

        assertThat(fixture.agents.invocationsOf(AgentRun.Role.REQUIREMENT_ANALYST)).hasSize(1);
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
    }

    @Test
    void structureFixLimitEndsInTechnicalFailure() {
        PrdDraftResult broken = withBlankSection(ClosedLoopScript.draft(TEMPLATE, "首次编写"), "open_questions");
        FakeAgentScript script = FakeAgentScript.of(List.of(
                new FakeAgentScript.Entry(
                        AgentRun.Role.REQUIREMENT_ANALYST,
                        "requirement-analysis",
                        List.of(
                                ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisWithQuestion())),
                                ScriptedReply.json(Json.toJson(ClosedLoopScript.analysisReady())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRODUCT_EXPERT,
                        "expert-consultation",
                        List.of(ScriptedReply.json(Json.toJson(ClosedLoopScript.consultation())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRD_AUTHOR,
                        "prd-drafting",
                        List.of(ScriptedReply.json(Json.toJson(broken))))));
        ClosedLoopFixture fixture = new ClosedLoopFixture(script);
        UUID workflowId = fixture.startAndClarify();
        fixture.requirementCommands.confirmBaseline(
                workflowId, ActorRole.PRODUCT_DECISION_MAKER, "confirm-1", ClosedLoopFixture.NOW);

        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.FAILED);
        assertThat(fixture.instance(workflowId).failureCode()).isEqualTo("STRUCTURE_FIX_LIMIT_REACHED");
        assertThat(fixture.instance(workflowId).draftFixAttempts()).isEqualTo(3);
        assertThat(fixture.store.latestRevision(ClosedLoopFixture.PROJECT_ID, ArtifactType.PRD).orElseThrow().version())
                .isEqualTo(ArtifactVersion.of(ArtifactType.PRD, 1, 3));
    }

    private static PrdDraftResult withBlankSection(PrdDraftResult draft, String sectionKey) {
        Map<String, String> sections = new LinkedHashMap<>(draft.sections());
        sections.put(sectionKey, "");
        return new PrdDraftResult(
                draft.contractVersion(),
                draft.mode(),
                draft.documentTitle(),
                sections,
                draft.markdown(),
                draft.coverage(),
                draft.assumptions(),
                draft.openItems(),
                draft.expertAdviceDispositions(),
                draft.scopeAdditions(),
                draft.changeSummary());
    }
}
