package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OutboxEventTest {

    private static final UUID EVENT_ID = UUID.randomUUID();

    private static OutboxEvent pending() {
        return OutboxEvent.pending(
                EVENT_ID, "WorkflowInstance", "wf-1", "PRD_DRAFT_REQUESTED", "{\"workflowId\":\"wf-1\"}",
                "outbox-key-1", ArtifactFixtures.NOW);
    }

    @Test
    void pendingEventFields() {
        OutboxEvent event = pending();

        assertThat(event.eventId()).isEqualTo(EVENT_ID);
        assertThat(event.aggregateType()).isEqualTo("WorkflowInstance");
        assertThat(event.aggregateId()).isEqualTo("wf-1");
        assertThat(event.eventType()).isEqualTo("PRD_DRAFT_REQUESTED");
        assertThat(event.idempotencyKey()).isEqualTo("outbox-key-1");
        assertThat(event.status()).isEqualTo(OutboxEvent.Status.PENDING);
        assertThat(event.attempts()).isZero();
        assertThat(event.claimedBy()).isNull();
        assertThat(event.claimedAt()).isNull();
        assertThat(event.processedAt()).isNull();
        assertThat(event.lastError()).isNull();
    }

    @Test
    void claimAndProcess() {
        OutboxEvent claimed = pending().claim("worker-1", ArtifactFixtures.LATER);
        OutboxEvent processed = claimed.markProcessed(ArtifactFixtures.LATER);

        assertThat(claimed.status()).isEqualTo(OutboxEvent.Status.CLAIMED);
        assertThat(claimed.attempts()).isEqualTo(1);
        assertThat(claimed.claimedBy()).isEqualTo("worker-1");
        assertThat(claimed.claimedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(processed.status()).isEqualTo(OutboxEvent.Status.PROCESSED);
        assertThat(processed.processedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(processed.lastError()).isNull();
    }

    @Test
    void failedEventCanBeClaimedAgain() {
        OutboxEvent failed = pending().claim("worker-1", ArtifactFixtures.LATER)
                .markFailed("Agent 调用失败", ArtifactFixtures.LATER);
        OutboxEvent retried = failed.claim("worker-2", ArtifactFixtures.LATER);

        assertThat(failed.status()).isEqualTo(OutboxEvent.Status.FAILED);
        assertThat(failed.lastError()).isEqualTo("Agent 调用失败");
        assertThat(retried.status()).isEqualTo(OutboxEvent.Status.CLAIMED);
        assertThat(retried.attempts()).isEqualTo(2);
        assertThat(retried.claimedBy()).isEqualTo("worker-2");
        assertThat(retried.lastError()).isNull();
    }

    @Test
    void releaseReturnsToPending() {
        OutboxEvent released = pending().claim("worker-1", ArtifactFixtures.LATER).release();

        assertThat(released.status()).isEqualTo(OutboxEvent.Status.PENDING);
        assertThat(released.claimedBy()).isNull();
        assertThat(released.claimedAt()).isNull();
        assertThat(released.attempts()).isEqualTo(1);
    }

    @Test
    void leaseExpiry() {
        OutboxEvent claimed = pending().claim("worker-1", ArtifactFixtures.NOW);
        Duration lease = Duration.ofSeconds(30);

        assertThat(claimed.isLeaseExpired(ArtifactFixtures.NOW.plusSeconds(10), lease)).isFalse();
        assertThat(claimed.isLeaseExpired(ArtifactFixtures.NOW.plusSeconds(31), lease)).isTrue();
        assertThat(pending().isLeaseExpired(ArtifactFixtures.NOW.plusSeconds(31), lease)).isFalse();
        assertThat(claimed.markProcessed(ArtifactFixtures.LATER)
                .isLeaseExpired(ArtifactFixtures.NOW.plusSeconds(31), lease)).isFalse();
    }

    @Test
    void reclaimExpiredLease() {
        OutboxEvent claimed = pending().claim("worker-1", ArtifactFixtures.NOW);
        Duration lease = Duration.ofSeconds(30);

        OutboxEvent reclaimed = claimed.reclaimExpired("worker-2", ArtifactFixtures.NOW.plusSeconds(31), lease);

        assertThat(reclaimed.claimedBy()).isEqualTo("worker-2");
        assertThat(reclaimed.attempts()).isEqualTo(2);
        assertThatThrownBy(() -> claimed.reclaimExpired("worker-2", ArtifactFixtures.NOW.plusSeconds(10), lease))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().reclaimExpired("worker-2", ArtifactFixtures.NOW.plusSeconds(31), lease))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void rejectsInvalidTransitions() {
        OutboxEvent claimed = pending().claim("worker-1", ArtifactFixtures.LATER);
        OutboxEvent processed = claimed.markProcessed(ArtifactFixtures.LATER);

        assertThatThrownBy(() -> claimed.claim("worker-2", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> processed.claim("worker-2", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().markProcessed(ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().markFailed("错误", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> pending().release()).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> claimed.markFailed(" ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> {
            claimed.markProcessed(null);
        }).isInstanceOf(NullPointerException.class);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> OutboxEvent.pending(
                null, "WorkflowInstance", "wf-1", "EVENT", "{}", "key", ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> OutboxEvent.pending(
                EVENT_ID, " ", "wf-1", "EVENT", "{}", "key", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutboxEvent.pending(
                EVENT_ID, "WorkflowInstance", " ", "EVENT", "{}", "key", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutboxEvent.pending(
                EVENT_ID, "WorkflowInstance", "wf-1", " ", "{}", "key", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> OutboxEvent.pending(
                EVENT_ID, "WorkflowInstance", "wf-1", "EVENT", null, "key", ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> OutboxEvent.pending(
                EVENT_ID, "WorkflowInstance", "wf-1", "EVENT", "{}", " ", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new OutboxEvent(
                EVENT_ID, "WorkflowInstance", "wf-1", "EVENT", "{}", "key", OutboxEvent.Status.PENDING,
                -1, null, null, null, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().claim(" ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> pending().claim("worker-1", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> pending().isLeaseExpired(null, Duration.ofSeconds(1)))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> pending().isLeaseExpired(ArtifactFixtures.NOW, null))
                .isInstanceOf(NullPointerException.class);
    }
}
