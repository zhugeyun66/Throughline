package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;
import org.junit.jupiter.api.Test;

class WorkflowRehydrationTest {

    @Test
    void snapshotRoundTripPreservesState() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();
        driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
        driver.fail(ActorRole.SYSTEM, "AGENT_TIMEOUT", "评审调用超时");
        driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);
        WorkflowInstance original = driver.instance();
        original.drainEvents();

        WorkflowSnapshot snapshot = original.snapshot();
        WorkflowInstance restored = WorkflowInstance.rehydrate(snapshot);

        assertThat(restored.snapshot()).isEqualTo(snapshot);
        assertThat(restored.state()).isEqualTo(WorkflowState.PRD_REVISING);
        assertThat(restored.autoRevisionRounds()).isEqualTo(1);
        assertThat(restored.automaticFailureRetries()).isEqualTo(1);
        assertThat(restored.templateVersion()).isEqualTo(WorkflowDriver.TEMPLATE_VERSION);
        assertThat(restored.lastEventSequence()).isEqualTo(original.lastEventSequence());
        assertThat(restored.drainEvents()).isEmpty();
    }

    @Test
    void rehydratedInstanceKeepsCountersAndVersionChecks() {
        WorkflowDriver driver = WorkflowDriver.started().toReviewing();
        driver.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
        driver.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
        driver.instance().drainEvents();

        WorkflowInstance restored = WorkflowInstance.rehydrate(driver.instance().snapshot());
        WorkflowDriver continued = WorkflowDriver.of(restored, WorkflowDriver.POLICY);

        WorkflowCommand stale = WorkflowCommand.plain(
                WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM, 0, "cmd-stale", WorkflowDriver.NOW, null);
        assertThatThrownBy(() -> continued.send(stale)).isInstanceOf(VersionConflictException.class);

        for (int round = 0; round < 2; round++) {
            continued.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM);
            continued.send(WorkflowCommandType.SUBMIT_REVISION, ActorRole.SYSTEM);
            continued.send(WorkflowCommandType.STRUCTURE_VALIDATION_PASSED, ActorRole.SYSTEM);
        }

        assertThat(restored.autoRevisionRounds()).isEqualTo(3);
        assertThatThrownBy(() -> continued.send(WorkflowCommandType.REVIEW_FOUND_DEFECTS, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_REVISION_LIMIT_REACHED"));
    }

    @Test
    void rehydratedInstanceKeepsAutomaticRetryBudget() {
        WorkflowDriver driver = WorkflowDriver.started();
        for (int attempt = 0; attempt < 3; attempt++) {
            driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");
            driver.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM);
        }
        driver.fail(ActorRole.SYSTEM, "CODEX_UNAVAILABLE", "Codex 连接器不可用");

        WorkflowInstance restored = WorkflowInstance.rehydrate(driver.instance().snapshot());
        WorkflowDriver continued = WorkflowDriver.of(restored, WorkflowDriver.POLICY);

        assertThat(restored.automaticFailureRetries()).isEqualTo(3);
        assertThatThrownBy(() -> continued.send(WorkflowCommandType.RETRY_FAILED_WORKFLOW, ActorRole.SYSTEM))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_RETRY_LIMIT_REACHED"));
    }

    @Test
    void rehydratedInstanceContinuesEventSequence() {
        WorkflowDriver driver = WorkflowDriver.started();
        long sequenceBefore = driver.instance().lastEventSequence();
        WorkflowInstance restored = WorkflowInstance.rehydrate(driver.instance().snapshot());

        restored.apply(
                WorkflowCommand.plain(
                        WorkflowCommandType.REQUEST_CLARIFICATION,
                        ActorRole.SYSTEM,
                        restored.version(),
                        "cmd-next",
                        WorkflowDriver.NOW,
                        null),
                WorkflowDriver.POLICY);

        assertThat(restored.drainEvents()).singleElement()
                .satisfies(event -> assertThat(event.sequence()).isEqualTo(sequenceBefore + 1));
    }

    @Test
    void snapshotRejectsInvalidValues() {
        assertThatThrownBy(() -> new WorkflowSnapshot(
                UUID.randomUUID(), "project-1", "TPL-v1.0", WorkflowState.REQUIREMENT_CLARIFYING,
                -1, 0, 0, 0, 0, 0, 0, null, null, null, null, null, null, "cmd", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowSnapshot(
                UUID.randomUUID(), "project-1", "TPL-v1.0", WorkflowState.REQUIREMENT_CLARIFYING,
                0, -1, 0, 0, 0, 0, 0, null, null, null, null, null, null, "cmd", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowSnapshot(
                UUID.randomUUID(), "project-1", "TPL-v1.0", WorkflowState.REQUIREMENT_CLARIFYING,
                0, 0, 0, 0, 0, 0, -1, null, null, null, null, null, null, "cmd", 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowSnapshot(
                UUID.randomUUID(), "project-1", "TPL-v1.0", WorkflowState.REQUIREMENT_CLARIFYING,
                0, 0, 0, 0, 0, 0, 0, null, null, null, null, null, null, "cmd", -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}