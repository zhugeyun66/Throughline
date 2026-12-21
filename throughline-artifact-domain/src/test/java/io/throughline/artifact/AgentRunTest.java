package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AgentRunTest {

    private static final UUID RUN_ID = UUID.randomUUID();

    private static AgentRun pending() {
        return AgentRun.pending(
                RUN_ID, AgentRun.Role.PRD_AUTHOR, "run-key-1",
                Map.of("requirementBaseline", "REQ-v1.0", "template", "TPL-v1.0"),
                "冻结需求 + 模板 v1.0", ArtifactFixtures.NOW);
    }

    @Test
    void pendingRunFields() {
        AgentRun run = pending();

        assertThat(run.runId()).isEqualTo(RUN_ID);
        assertThat(run.role()).isEqualTo(AgentRun.Role.PRD_AUTHOR);
        assertThat(run.idempotencyKey()).isEqualTo("run-key-1");
        assertThat(run.inputVersions()).containsEntry("template", "TPL-v1.0");
        assertThat(run.inputSummary()).isEqualTo("冻结需求 + 模板 v1.0");
        assertThat(run.status()).isEqualTo(AgentRun.Status.PENDING);
        assertThat(run.isFinished()).isFalse();
        assertThat(run.startedAt()).isNull();
        assertThat(run.finishedAt()).isNull();
        assertThat(run.inputTokens()).isZero();
        assertThat(run.cost()).isNull();
    }

    @Test
    void successfulLifecycle() {
        AgentRun running = pending().start(ArtifactFixtures.LATER);
        AgentRun succeeded = running.succeed("PRD 候选稿", 1200, 3400, new BigDecimal("0.42"), ArtifactFixtures.LATER);

        assertThat(running.status()).isEqualTo(AgentRun.Status.RUNNING);
        assertThat(running.startedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(succeeded.status()).isEqualTo(AgentRun.Status.SUCCEEDED);
        assertThat(succeeded.outputSummary()).isEqualTo("PRD 候选稿");
        assertThat(succeeded.inputTokens()).isEqualTo(1200);
        assertThat(succeeded.outputTokens()).isEqualTo(3400);
        assertThat(succeeded.cost()).isEqualByComparingTo("0.42");
        assertThat(succeeded.startedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(succeeded.finishedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(succeeded.isFinished()).isTrue();
        assertThat(succeeded.errorCode()).isNull();
    }

    @Test
    void failureAndTimeout() {
        AgentRun failed = pending().start(ArtifactFixtures.LATER)
                .fail("AGENT_TIMEOUT", "调用超时", ArtifactFixtures.LATER);
        AgentRun timedOut = pending().start(ArtifactFixtures.LATER).timeout(ArtifactFixtures.LATER);
        AgentRun failedBeforeStart = pending().fail("CONNECTOR_ERROR", "连接器不可用", ArtifactFixtures.LATER);

        assertThat(failed.status()).isEqualTo(AgentRun.Status.FAILED);
        assertThat(failed.errorCode()).isEqualTo("AGENT_TIMEOUT");
        assertThat(failed.errorMessage()).isEqualTo("调用超时");
        assertThat(failed.finishedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(timedOut.status()).isEqualTo(AgentRun.Status.TIMED_OUT);
        assertThat(failedBeforeStart.status()).isEqualTo(AgentRun.Status.FAILED);
        assertThat(failedBeforeStart.startedAt()).isNull();
    }

    @Test
    void cancelFromPendingOrRunning() {
        AgentRun cancelledFromPending = pending().cancel(ArtifactFixtures.LATER);
        AgentRun cancelledFromRunning = pending().start(ArtifactFixtures.LATER).cancel(ArtifactFixtures.LATER);

        assertThat(cancelledFromPending.status()).isEqualTo(AgentRun.Status.CANCELLED);
        assertThat(cancelledFromRunning.status()).isEqualTo(AgentRun.Status.CANCELLED);
        assertThat(cancelledFromRunning.isFinished()).isTrue();
    }

    @Test
    void rejectsInvalidTransitions() {
        AgentRun running = pending().start(ArtifactFixtures.LATER);
        AgentRun succeeded = running.succeed("输出", 1, 1, BigDecimal.ONE, ArtifactFixtures.LATER);

        assertThatThrownBy(() -> pending().succeed("输出", 1, 1, BigDecimal.ONE, ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> running.start(ArtifactFixtures.LATER)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> succeeded.fail("LATE", "已成功", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> succeeded.cancel(ArtifactFixtures.LATER)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> succeeded.timeout(ArtifactFixtures.LATER)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> AgentRun.pending(
                null, AgentRun.Role.PRD_AUTHOR, "key", Map.of(), null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AgentRun.pending(
                RUN_ID, null, "key", Map.of(), null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AgentRun.pending(
                RUN_ID, AgentRun.Role.PRD_AUTHOR, " ", Map.of(), null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AgentRun.pending(
                RUN_ID, AgentRun.Role.PRD_AUTHOR, "key", Map.of(), null, null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new AgentRun(
                RUN_ID, AgentRun.Role.PRD_AUTHOR, "key", Map.of(), null, null, AgentRun.Status.PENDING,
                null, null, -1, 0, null, ArtifactFixtures.NOW, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().start(null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> pending().start(ArtifactFixtures.LATER).succeed(null, 1, 1, null, ArtifactFixtures.LATER))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> pending().fail(" ", "消息", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().fail("CODE", " ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nullInputVersionsBecomeEmpty() {
        AgentRun run = AgentRun.pending(
                RUN_ID, AgentRun.Role.PRD_REVIEWER, "key", null, null, ArtifactFixtures.NOW);

        assertThat(run.inputVersions()).isEmpty();
        assertThat(run.role()).isEqualTo(AgentRun.Role.PRD_REVIEWER);
    }
}