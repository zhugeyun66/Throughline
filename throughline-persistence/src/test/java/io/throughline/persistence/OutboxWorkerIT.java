package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.OutboxEvent;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.outbox.OutboxWorker;
import io.throughline.persistence.outbox.ProcessOutcome;
import io.throughline.persistence.outbox.TypedOutboxHandler;
import io.throughline.persistence.workflow.ArtifactWrite;
import io.throughline.persistence.workflow.OutboxRequest;
import io.throughline.persistence.workflow.WorkflowCommitService;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class OutboxWorkerIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final String EVENT_TYPE = "PRD_DRAFT_REQUESTED";

    @Autowired
    private WorkflowCommitService commitService;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private ArtifactRepository artifactRepository;

    @Test
    void workerClaimsProcessesAndMarksEvent() {
        createWorkflowWithOutbox(EVENT_TYPE, "outbox-1");
        List<Integer> handled = new CopyOnWriteArrayList<>();
        TypedOutboxHandler handler = handler(event -> {
            handled.add(event.attempts());
            artifactRepository.appendIfAbsent(prd("PRD-v1.0 内容"));
        });
        OutboxWorker worker = worker(handler);

        Optional<ProcessOutcome> first = worker.processNext("worker-1");
        Optional<ProcessOutcome> second = worker.processNext("worker-1");

        assertThat(first).isPresent();
        assertThat(first.get().success()).isTrue();
        assertThat(first.get().attempts()).isEqualTo(1);
        assertThat(second).isEmpty();
        assertThat(handled).containsExactly(1);
        OutboxEvent stored = outboxRepository.findByIdempotencyKey("outbox-1").orElseThrow();
        assertThat(stored.status()).isEqualTo(OutboxEvent.Status.PROCESSED);
        assertThat(stored.attempts()).isEqualTo(1);
        assertThat(stored.claimedBy()).isEqualTo("worker-1");
        assertThat(stored.processedAt()).isEqualTo(NOW);
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);
    }

    @Test
    void duplicateDeliveryAfterCrashDoesNotCreateDuplicateArtifacts() {
        createWorkflowWithOutbox(EVENT_TYPE, "outbox-crash");
        AtomicBoolean firstCall = new AtomicBoolean(true);
        TypedOutboxHandler crashingHandler = handler(event -> {
            artifactRepository.appendIfAbsent(prd("PRD-v1.0 内容"));
            if (firstCall.getAndSet(false)) {
                throw new IllegalStateException("模拟写入产物后崩溃");
            }
        });
        OutboxWorker worker = worker(crashingHandler);

        Optional<ProcessOutcome> first = worker.processNext("worker-1");
        OutboxEvent afterCrash = outboxRepository.findByIdempotencyKey("outbox-crash").orElseThrow();
        Optional<ProcessOutcome> second = worker.processNext("worker-2");
        OutboxEvent afterRetry = outboxRepository.findByIdempotencyKey("outbox-crash").orElseThrow();

        assertThat(first).isPresent();
        assertThat(first.get().success()).isFalse();
        assertThat(afterCrash.status()).isEqualTo(OutboxEvent.Status.FAILED);
        assertThat(afterCrash.attempts()).isEqualTo(1);
        assertThat(afterCrash.lastError()).contains("模拟写入产物后崩溃");
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);

        assertThat(second).isPresent();
        assertThat(second.get().success()).isTrue();
        assertThat(afterRetry.status()).isEqualTo(OutboxEvent.Status.PROCESSED);
        assertThat(afterRetry.attempts()).isEqualTo(2);
        assertThat(afterRetry.claimedBy()).isEqualTo("worker-2");
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);
    }

    @Test
    void leaseBlocksOtherWorkersUntilExpiry() {
        createWorkflowWithOutbox(EVENT_TYPE, "outbox-lease");
        Duration lease = Duration.ofMinutes(5);

        Optional<OutboxEvent> claimed = outboxRepository.claimNext("worker-1", NOW, lease);
        Optional<OutboxEvent> blocked = outboxRepository.claimNext("worker-2", NOW.plusSeconds(60), lease);
        Optional<OutboxEvent> reclaimed = outboxRepository.claimNext("worker-2", NOW.plusSeconds(301), lease);

        assertThat(claimed).isPresent();
        assertThat(claimed.get().claimedBy()).isEqualTo("worker-1");
        assertThat(blocked).isEmpty();
        assertThat(reclaimed).isPresent();
        assertThat(reclaimed.get().claimedBy()).isEqualTo("worker-2");
        assertThat(reclaimed.get().attempts()).isEqualTo(2);
    }

    @Test
    void unknownEventTypeIsMarkedFailed() {
        createWorkflowWithOutbox("UNKNOWN_EVENT", "outbox-unknown");
        OutboxWorker worker = worker(handler(event -> {
        }));

        Optional<ProcessOutcome> outcome = worker.processNext("worker-1");

        assertThat(outcome).isPresent();
        assertThat(outcome.get().success()).isFalse();
        OutboxEvent stored = outboxRepository.findByIdempotencyKey("outbox-unknown").orElseThrow();
        assertThat(stored.status()).isEqualTo(OutboxEvent.Status.FAILED);
        assertThat(stored.lastError()).contains("没有处理器支持事件类型");
    }

    @Test
    void handlerFailureMarksEventFailedAndNextWorkerCanRetry() {
        createWorkflowWithOutbox(EVENT_TYPE, "outbox-retry");
        AtomicBoolean failOnce = new AtomicBoolean(true);
        TypedOutboxHandler handler = handler(event -> {
            if (failOnce.getAndSet(false)) {
                throw new IllegalStateException("第一次处理失败");
            }
            artifactRepository.appendIfAbsent(prd("PRD-v1.0 内容"));
        });
        OutboxWorker worker = worker(handler);

        Optional<ProcessOutcome> failed = worker.processNext("worker-1");
        Optional<ProcessOutcome> retried = worker.processNext("worker-2");

        assertThat(failed).isPresent();
        assertThat(failed.get().success()).isFalse();
        assertThat(retried).isPresent();
        assertThat(retried.get().success()).isTrue();
        OutboxEvent stored = outboxRepository.findByIdempotencyKey("outbox-retry").orElseThrow();
        assertThat(stored.status()).isEqualTo(OutboxEvent.Status.PROCESSED);
        assertThat(stored.attempts()).isEqualTo(2);
    }

    private OutboxWorker worker(TypedOutboxHandler handler) {
        return new OutboxWorker(
                outboxRepository, List.of(handler), Duration.ofMinutes(5), Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private TypedOutboxHandler handler(java.util.function.Consumer<OutboxEvent> action) {
        return new TypedOutboxHandler() {
            @Override
            public boolean supports(String eventType) {
                return EVENT_TYPE.equals(eventType);
            }

            @Override
            public void handle(OutboxEvent event) {
                action.accept(event);
            }
        };
    }

    private void createWorkflowWithOutbox(String eventType, String outboxKey) {
        commitService.create(
                "project-1",
                "TPL-v1.0",
                ActorRole.SYSTEM,
                "create-" + UUID.randomUUID(),
                NOW,
                List.of(new OutboxRequest(
                        "WorkflowInstance", "wf-1", eventType, "{\"workflowId\":\"wf-1\"}", outboxKey, NOW)));
    }

    private static ArtifactWrite prd(String content) {
        return new ArtifactWrite(
                "project-1",
                ArtifactType.PRD,
                ArtifactVersion.of(ArtifactType.PRD, 1, 0),
                content,
                Map.of("requirementBaseline", "REQ-v1.0", "template", "TPL-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "首次编写",
                NOW);
    }
}
