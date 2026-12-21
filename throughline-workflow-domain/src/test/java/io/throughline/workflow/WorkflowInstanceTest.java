package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkflowInstanceTest {

    @Test
    void startCreatesInstanceInClarifyingState() {
        WorkflowInstance instance = WorkflowInstance.start(
                "project-1", "TPL-v1.0", ActorRole.SYSTEM, "cmd-start", WorkflowDriver.NOW);

        assertThat(instance.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(instance.version()).isZero();
        assertThat(instance.projectId()).isEqualTo("project-1");
        assertThat(instance.templateVersion()).isEqualTo("TPL-v1.0");
        assertThat(instance.lastIdempotencyKey()).isEqualTo("cmd-start");
        assertThat(instance.drainEvents()).singleElement().satisfies(event -> {
            assertThat(event.type()).isEqualTo(WorkflowEventType.WORKFLOW_STARTED);
            assertThat(event.sequence()).isEqualTo(1);
            assertThat(event.fromState()).isNull();
            assertThat(event.toState()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
            assertThat(event.command()).isNull();
            assertThat(event.actor()).isEqualTo(ActorRole.SYSTEM);
            assertThat(event.occurredAt()).isEqualTo(WorkflowDriver.NOW);
        });
    }

    @Test
    void startRejectsInvalidArguments() {
        assertThatThrownBy(() -> WorkflowInstance.start(" ", "TPL-v1.0", ActorRole.SYSTEM, "cmd", WorkflowDriver.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkflowInstance.start("project-1", "", ActorRole.SYSTEM, "cmd", WorkflowDriver.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkflowInstance.start("project-1", "TPL-v1.0", ActorRole.SYSTEM, " ", WorkflowDriver.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WorkflowInstance.start("project-1", "TPL-v1.0", null, "cmd", WorkflowDriver.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> WorkflowInstance.start("project-1", "TPL-v1.0", ActorRole.SYSTEM, "cmd", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void happyPathFromRequirementToExport() {
        WorkflowDriver driver = WorkflowDriver.started().toExported();

        WorkflowInstance instance = driver.instance();
        assertThat(instance.state()).isEqualTo(WorkflowState.EXPORTED);
        assertThat(instance.state().isTerminal()).isTrue();
        assertThat(instance.version()).isEqualTo(8);
        assertThat(instance.boundBaselineVersion()).isEqualTo("REQ-v1.0");
        assertThat(instance.exportedPrdVersion()).isEqualTo("PRD-v1.0");

        List<WorkflowEvent> events = instance.drainEvents();
        assertThat(events).hasSize(9);
        assertThat(events).extracting(WorkflowEvent::sequence).containsExactly(1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L, 9L);
        assertThat(events.get(8).toState()).isEqualTo(WorkflowState.EXPORTED);
        assertThat(events.get(8).versionAfter()).isEqualTo(8);
        assertThat(events.get(8).command()).isEqualTo(WorkflowCommandType.EXPORT_PRD);
        assertThat(instance.drainEvents()).isEmpty();
    }

    @Test
    void illegalCommandIsRejectedWithoutSideEffects() {
        WorkflowDriver driver = WorkflowDriver.started();
        driver.instance().drainEvents();

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM))
                .isInstanceOf(IllegalTransitionException.class)
                .satisfies(thrown -> assertThat(((WorkflowException) thrown).workflowId())
                        .isEqualTo(driver.instance().id()));

        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(driver.version()).isZero();
        assertThat(driver.instance().drainEvents()).isEmpty();
    }

    @Test
    void unauthorizedActorIsRejected() {
        WorkflowDriver driver = WorkflowDriver.started().toWaitingBaselineConfirm();

        assertThatThrownBy(() -> driver.confirmBaseline(ActorRole.PROJECT_MEMBER, FreezeReadiness.ready()))
                .isInstanceOf(UnauthorizedTransitionException.class)
                .satisfies(thrown -> {
                    UnauthorizedTransitionException exception = (UnauthorizedTransitionException) thrown;
                    assertThat(exception.actor()).isEqualTo(ActorRole.PROJECT_MEMBER);
                    assertThat(exception.allowedRoles()).containsExactly(ActorRole.PRODUCT_DECISION_MAKER);
                });

        assertThat(driver.state()).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
        assertThat(driver.version()).isEqualTo(3);
    }

    @Test
    void staleExpectedVersionIsRejected() {
        WorkflowDriver driver = WorkflowDriver.started();
        WorkflowCommand stale = WorkflowCommand.plain(
                WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 7, "cmd-stale", WorkflowDriver.NOW, null);

        assertThatThrownBy(() -> driver.send(stale))
                .isInstanceOf(VersionConflictException.class)
                .satisfies(thrown -> {
                    VersionConflictException conflict = (VersionConflictException) thrown;
                    assertThat(conflict.currentVersion()).isZero();
                    assertThat(conflict.expectedVersion()).isEqualTo(7);
                });

        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(driver.version()).isZero();
    }

    @Test
    void replayingSameIdempotencyKeyDoesNotAdvance() {
        WorkflowDriver driver = WorkflowDriver.started();
        WorkflowCommand command = WorkflowCommand.plain(
                WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-replay", WorkflowDriver.NOW, null);

        driver.send(command);
        driver.send(command);

        assertThat(driver.state()).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(driver.version()).isEqualTo(1);
        assertThat(driver.instance().drainEvents()).hasSize(2);
    }

    @Test
    void terminalStatesRejectEveryCommand() {
        WorkflowDriver exported = WorkflowDriver.started().toExported();
        assertThatThrownBy(() -> exported.send(WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PROJECT_MEMBER, "不再需要"))
                .isInstanceOf(IllegalTransitionException.class);
        assertThatThrownBy(() -> exported.fail(ActorRole.SYSTEM, "LATE_FAILURE", "终态后失败"))
                .isInstanceOf(IllegalTransitionException.class);

        WorkflowDriver cancelled = WorkflowDriver.started();
        cancelled.send(WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PROJECT_MEMBER, "需求取消");
        assertThat(cancelled.state()).isEqualTo(WorkflowState.CANCELLED);
        assertThat(cancelled.instance().cancelReason()).isEqualTo("需求取消");
        assertThatThrownBy(() -> cancelled.send(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM))
                .isInstanceOf(IllegalTransitionException.class);
    }

    @Test
    void cancelRequiresReason() {
        WorkflowDriver driver = WorkflowDriver.started();

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PROJECT_MEMBER))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("CANCEL_REASON_REQUIRED"));

        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
    }

    @Test
    void cancelIsAllowedFromFailedState() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();
        driver.fail(ActorRole.SYSTEM, "AGENT_TIMEOUT", "Codex 调用超时");
        assertThat(driver.state()).isEqualTo(WorkflowState.FAILED);

        driver.send(WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PRODUCT_DECISION_MAKER, "放弃本次需求");

        assertThat(driver.state()).isEqualTo(WorkflowState.CANCELLED);
    }

    @Test
    void failureIsAllowedFromAnyNonTerminalState() {
        WorkflowDriver clarifying = WorkflowDriver.started();
        clarifying.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
        assertThat(clarifying.state()).isEqualTo(WorkflowState.FAILED);
        assertThat(clarifying.instance().failedFromState()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);

        WorkflowDriver waitingDecision = WorkflowDriver.started().toDrafting();
        waitingDecision.consult(ActorRole.SYSTEM, ConsultationTrigger.PRE_DRAFT, "起草前会诊");
        waitingDecision.send(WorkflowCommandType.RAISE_USER_DECISION, ActorRole.SYSTEM);
        waitingDecision.fail(ActorRole.SYSTEM, "CONTEXT_STORE_UNAVAILABLE", "上下文存储不可写");
        assertThat(waitingDecision.state()).isEqualTo(WorkflowState.FAILED);
        assertThat(waitingDecision.instance().failedFromState()).isEqualTo(WorkflowState.WAITING_USER_DECISION);

        assertThatThrownBy(() -> waitingDecision.fail(ActorRole.SYSTEM, "AGAIN", "已经在失败状态"))
                .isInstanceOf(IllegalTransitionException.class);
    }

    @Test
    void onlySystemCanFailWorkflow() {
        WorkflowDriver driver = WorkflowDriver.started();

        assertThatThrownBy(() -> driver.fail(ActorRole.PROJECT_MEMBER, "MANUAL", "人工标记失败"))
                .isInstanceOf(UnauthorizedTransitionException.class);

        assertThat(driver.state()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
    }

    @Test
    void failRecordsSourceStateAndRetryRestoresIt() {
        WorkflowDriver driver = WorkflowDriver.started().toDrafting();
        driver.fail(ActorRole.SYSTEM, "AGENT_TIMEOUT", "Codex 调用超时");

        WorkflowInstance instance = driver.instance();
        assertThat(instance.state()).isEqualTo(WorkflowState.FAILED);
        assertThat(instance.state().isFailed()).isTrue();
        assertThat(instance.failedFromState()).isEqualTo(WorkflowState.PRD_DRAFTING);
        assertThat(instance.failureCode()).isEqualTo("AGENT_TIMEOUT");
        assertThat(instance.failureMessage()).isEqualTo("Codex 调用超时");

        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);

        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_DRAFTING);
        assertThat(instance.failedFromState()).isNull();
        assertThat(instance.failureCode()).isNull();
        assertThat(instance.failureMessage()).isNull();
    }

    @Test
    void retryRequiresRecordedFailureSource() {
        WorkflowSnapshot snapshot = new WorkflowSnapshot(
                UUID.randomUUID(), "project-1", "TPL-v1.0", WorkflowState.FAILED, 4,
                0, 0, 0, 0, 0, 0, "REQ-v1.0", null, null, null, null, null, "cmd-4", 5);
        WorkflowDriver driver = WorkflowDriver.of(WorkflowInstance.rehydrate(snapshot), WorkflowDriver.POLICY);

        assertThatThrownBy(() -> driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code()).isEqualTo("NOT_RETRYABLE"));
    }

    @Test
    void baselineFreezeRequiresReadiness() {
        WorkflowDriver driver = WorkflowDriver.started().toWaitingBaselineConfirm();
        FreezeReadiness notReady = new FreezeReadiness(2, 0, true, true, true);

        assertThatThrownBy(() -> driver.confirmBaseline(ActorRole.PRODUCT_DECISION_MAKER, notReady))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("BASELINE_NOT_FREEZABLE"));

        assertThat(driver.state()).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
        assertThat(driver.instance().boundBaselineVersion()).isNull();
    }

    @Test
    void acceptanceRequiresReadiness() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();
        AcceptanceReadiness notReady = new AcceptanceReadiness(1, 0, 0, 0, 0, 0);

        assertThatThrownBy(() -> driver.acceptReview(ActorRole.SYSTEM, notReady))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("ACCEPTANCE_CONDITIONS_NOT_MET"));

        assertThat(driver.state()).isEqualTo(WorkflowState.PRD_REVIEWING);
    }

    @Test
    void templateVersionIsImmutableForTheWholeWorkflow() throws Exception {
        WorkflowDriver driver = WorkflowDriver.started().toExported();
        assertThat(driver.instance().templateVersion()).isEqualTo(WorkflowDriver.TEMPLATE_VERSION);

        Field field = WorkflowInstance.class.getDeclaredField("templateVersion");
        assertThat(Modifier.isFinal(field.getModifiers())).isTrue();
        assertThat(Arrays.stream(WorkflowInstance.class.getMethods()).map(Method::getName))
                .doesNotContain("setTemplateVersion");
    }

    @Test
    void stateFlagsMatchDesign() {
        assertThat(WorkflowState.WAITING_USER_CLARIFICATION.isWaitingForUser()).isTrue();
        assertThat(WorkflowState.WAITING_BASELINE_CONFIRM.isWaitingForUser()).isTrue();
        assertThat(WorkflowState.WAITING_USER_DECISION.isWaitingForUser()).isTrue();
        assertThat(WorkflowState.PRD_DRAFTING.isWaitingForUser()).isFalse();
        assertThat(WorkflowState.EXPORTED.isTerminal()).isTrue();
        assertThat(WorkflowState.CANCELLED.isTerminal()).isTrue();
        assertThat(WorkflowState.FAILED.isTerminal()).isFalse();
        assertThat(ActorRole.SYSTEM.isHuman()).isFalse();
        assertThat(ActorRole.PROJECT_MEMBER.isHuman()).isTrue();
        assertThat(ActorRole.PRODUCT_DECISION_MAKER.isHuman()).isTrue();
        assertThat(ActorRole.TEMPLATE_ADMIN.isHuman()).isTrue();
        assertThat(ConsultationTrigger.PRE_DRAFT.isAutomatic()).isTrue();
        assertThat(ConsultationTrigger.PRE_SUBMIT.isAutomatic()).isTrue();
        assertThat(ConsultationTrigger.ON_DEMAND.isAutomatic()).isFalse();
    }
}