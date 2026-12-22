package io.throughline.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.RecordedInvocation;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.workflow.UnauthorizedTransitionException;
import io.throughline.workflow.VersionConflictException;
import io.throughline.workflow.WorkflowState;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 端到端闭环：澄清 → 冻结 → 编写 → 专家咨询 → 结构校验 → 评审 → 修订 → 复查 → 验收 → 导出。
 *
 * <p>全部由可回放假 Agent 驱动，状态与产物走内存端口；真实落库链路见持久化模块的集成测试。
 */
class PrdClosedLoopTest {

    private final ClosedLoopFixture fixture = new ClosedLoopFixture();

    @Test
    void fakeAgentsRunClosedLoopFromClarificationToExport() {
        UUID workflowId = fixture.startAndClarify();
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);

        fixture.confirmBaseline(workflowId);
        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.ACCEPTANCE_READY);
        assertThat(fixture.store.latestRevision(ClosedLoopFixture.PROJECT_ID, ArtifactType.PRD).orElseThrow().version())
                .isEqualTo(ArtifactVersion.of(ArtifactType.PRD, 1, 1));
        assertThat(fixture.store.consultations(ClosedLoopFixture.PROJECT_ID)).hasSize(2);
        assertThat(fixture.store.baselines(ClosedLoopFixture.PROJECT_ID))
                .last()
                .satisfies(baseline -> assertThat(baseline.status().name()).isEqualTo("FROZEN"));
        assertThat(fixture.store.agentRuns()).isNotEmpty()
                .allSatisfy(run -> assertThat(run.status()).isEqualTo(AgentRun.Status.SUCCEEDED));

        String exported = fixture.exportCommands.export(
                workflowId, ClosedLoopFixture.OWNER, fixture.version(workflowId), "export-1", ClosedLoopFixture.NOW);

        assertThat(exported).isEqualTo("PRD-v1.1");
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.EXPORTED);
        assertThat(fixture.instance(workflowId).exportedPrdVersion()).isEqualTo("PRD-v1.1");
        assertThat(fixture.auditEntries)
                .extracting(io.throughline.application.security.AuditEntry::action)
                .containsExactly("CONFIRM_BASELINE", "EXPORT_PRD");
    }

    @Test
    void reviewInputCarriesPreviousFindingsAndStaysIsolated() {
        UUID workflowId = fixture.startAndClarify();
        fixture.confirmBaseline(workflowId);
        fixture.store.drain(fixture.executor);

        List<RecordedInvocation> reviews = fixture.agents.invocationsOf(AgentRun.Role.PRD_REVIEWER);
        assertThat(reviews).hasSize(2);
        PrdReviewInput first = (PrdReviewInput) reviews.get(0).input();
        PrdReviewInput recheck = (PrdReviewInput) reviews.get(1).input();

        assertThat(first.round()).isEqualTo(1);
        assertThat(first.previousFindings()).isEmpty();
        assertThat(recheck.round()).isEqualTo(2);
        assertThat(recheck.previousFindings())
                .singleElement()
                .satisfies(finding -> assertThat(finding.findingId()).isEqualTo(ClosedLoopScript.FINDING_ID));
        assertThat(recheck.prdVersion()).isEqualTo("PRD-v1.1");
    }

    @Test
    void duplicateDeliveryDoesNotAdvanceWorkflowTwice() {
        UUID workflowId = fixture.startWorkflow();
        fixture.store.drain(fixture.executor);
        AgentTaskPayload payload = AgentTaskPayload.of(
                AgentTaskType.REQUIREMENT_ANALYSIS,
                workflowId,
                ClosedLoopFixture.PROJECT_ID,
                "requirement-analysis",
                "start-1-analysis");

        fixture.executor.execute(payload);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(fixture.store.baselines(ClosedLoopFixture.PROJECT_ID)).hasSize(1);
        assertThat(fixture.agents.invocationsOf(AgentRun.Role.REQUIREMENT_ANALYST)).hasSize(1);
    }

    @Test
    void exportIsRejectedBeforeAcceptance() {
        UUID workflowId = fixture.startWorkflow();

        assertThatThrownBy(() -> fixture.exportCommands.export(
                        workflowId, ClosedLoopFixture.OWNER, fixture.version(workflowId), "export-1", ClosedLoopFixture.NOW))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("只有满足验收条件后才能导出");
    }

    @Test
    void confirmingBaselineRequiresDecisionMaker() {
        UUID workflowId = fixture.startAndClarify();

        assertThatThrownBy(() -> fixture.requirementCommands.confirmBaseline(
                        workflowId, ClosedLoopFixture.MEMBER, fixture.version(workflowId), "confirm-1", ClosedLoopFixture.NOW))
                .isInstanceOf(UnauthorizedTransitionException.class);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
    }

    @Test
    void staleExpectedVersionIsRejected() {
        UUID workflowId = fixture.startAndClarify();
        long current = fixture.version(workflowId);

        assertThatThrownBy(() -> fixture.requirementCommands.confirmBaseline(
                        workflowId, ClosedLoopFixture.OWNER, current - 1, "confirm-stale", ClosedLoopFixture.NOW))
                .isInstanceOf(VersionConflictException.class);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
        assertThat(fixture.auditEntries).isEmpty();
    }

    @Test
    void onDemandConsultationDoesNotBreakTheLoop() {
        UUID workflowId = fixture.startAndClarify();
        fixture.confirmBaseline(workflowId);

        fixture.consultationCommands.requestOnDemandConsultation(
                workflowId, "登录规则", "锁定时长如何设定？", ClosedLoopFixture.MEMBER,
                fixture.version(workflowId), "ondemand-1", ClosedLoopFixture.NOW);
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.EXPERT_CONSULTING);

        fixture.store.drain(fixture.executor);

        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.ACCEPTANCE_READY);
        assertThat(fixture.instance(workflowId).onDemandConsultations()).isEqualTo(1);
        assertThat(fixture.instance(workflowId).autoConsultations()).isEqualTo(2);
    }
}
