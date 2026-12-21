package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class WorkflowCommandValidationTest {

    private static final Instant NOW = WorkflowDriver.NOW;

    @Test
    void plainCommandValidatesArguments() {
        assertThatThrownBy(() -> WorkflowCommand.plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, " ", NOW, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkflowCommand.plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, -1, "cmd", NOW, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkflowCommand.plain(WorkflowCommandType.REQUEST_CLARIFICATION, null, 0, "cmd", NOW, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> WorkflowCommand.plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd", null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> WorkflowCommand.plain(null, ActorRole.SYSTEM, 0, "cmd", NOW, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void plainCommandKeepsReason() {
        WorkflowCommand command = WorkflowCommand.plain(
                WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PROJECT_MEMBER, 3, "cmd", NOW, "需求取消");

        assertThat(command.type()).isEqualTo(WorkflowCommandType.CANCEL_WORKFLOW);
        assertThat(command.reason()).isEqualTo("需求取消");
        assertThat(command.actor()).isEqualTo(ActorRole.PROJECT_MEMBER);
        assertThat(command.expectedVersion()).isEqualTo(3);
        assertThat(command.issuedAt()).isEqualTo(NOW);
    }

    @Test
    void confirmBaselineValidatesPayload() {
        assertThatThrownBy(() -> new WorkflowCommand.ConfirmBaseline(
                ActorRole.PRODUCT_DECISION_MAKER, 0, "cmd", NOW, null, " ", FreezeReadiness.ready()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowCommand.ConfirmBaseline(
                ActorRole.PRODUCT_DECISION_MAKER, 0, "cmd", NOW, null, "REQ-v1.0", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void consultationValidatesPayload() {
        assertThatThrownBy(() -> new WorkflowCommand.RequestExpertConsultation(
                ActorRole.SYSTEM, 0, "cmd", NOW, null, ConsultationTrigger.PRE_DRAFT, " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowCommand.RequestExpertConsultation(
                ActorRole.SYSTEM, 0, "cmd", NOW, null, null, "主题"))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void reviewAcceptedValidatesPayload() {
        assertThatThrownBy(() -> new WorkflowCommand.ReviewAccepted(ActorRole.SYSTEM, 0, "cmd", NOW, null, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void failWorkflowValidatesPayload() {
        assertThatThrownBy(() -> new WorkflowCommand.FailWorkflow(ActorRole.SYSTEM, 0, "cmd", NOW, null, " ", "消息"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowCommand.FailWorkflow(ActorRole.SYSTEM, 0, "cmd", NOW, null, "CODE", " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void exportPrdValidatesPayload() {
        assertThatThrownBy(() -> new WorkflowCommand.ExportPrd(
                ActorRole.PRODUCT_DECISION_MAKER, 0, "cmd", NOW, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void commandTypesExposePayloadRequirement() {
        assertThat(WorkflowCommandType.CONFIRM_BASELINE.requiresPayload()).isTrue();
        assertThat(WorkflowCommandType.REQUEST_EXPERT_CONSULTATION.requiresPayload()).isTrue();
        assertThat(WorkflowCommandType.REVIEW_ACCEPTED.requiresPayload()).isTrue();
        assertThat(WorkflowCommandType.FAIL_WORKFLOW.requiresPayload()).isTrue();
        assertThat(WorkflowCommandType.EXPORT_PRD.requiresPayload()).isTrue();
        assertThat(WorkflowCommandType.REQUEST_CLARIFICATION.requiresPayload()).isFalse();
        assertThat(WorkflowCommandType.CANCEL_WORKFLOW.requiresPayload()).isFalse();
    }

    @Test
    void guardDecisionValidatesRejection() {
        assertThat(GuardDecision.allow().allowed()).isTrue();
        assertThat(GuardDecision.deny("CODE", "说明").overridableByHuman()).isFalse();
        assertThat(GuardDecision.denyLoopLimit("CODE", "说明").overridableByHuman()).isTrue();
        assertThatThrownBy(() -> GuardDecision.deny(" ", "说明")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> GuardDecision.deny("CODE", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new GuardDecision(false, null, "说明", false)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void transitionContextValidatesArguments() {
        WorkflowInstance instance = WorkflowInstance.start("project-1", "TPL-v1.0", ActorRole.SYSTEM, "cmd", NOW);
        WorkflowCommand command = WorkflowCommand.plain(
                WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-2", NOW, null);

        assertThatThrownBy(() -> new TransitionContext(null, command, WorkflowPolicy.defaults()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TransitionContext(instance, null, WorkflowPolicy.defaults()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new TransitionContext(instance, command, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void applyValidatesArguments() {
        WorkflowInstance instance = WorkflowInstance.start("project-1", "TPL-v1.0", ActorRole.SYSTEM, "cmd", NOW);
        WorkflowCommand command = WorkflowCommand.plain(
                WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-2", NOW, null);

        assertThatThrownBy(() -> instance.apply(null, WorkflowPolicy.defaults())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> instance.apply(command, null)).isInstanceOf(NullPointerException.class);
    }
}