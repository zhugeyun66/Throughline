package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.artifact.DuplicateArtifactRevisionException;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.workflow.ArtifactWrite;
import io.throughline.persistence.workflow.OutboxRequest;
import io.throughline.persistence.workflow.WorkflowCommitService;
import io.throughline.persistence.workflow.WorkflowEventStore;
import io.throughline.persistence.workflow.WorkflowInstanceRepository;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.ConsultationTrigger;
import io.throughline.workflow.FreezeReadiness;
import io.throughline.workflow.GuardViolationException;
import io.throughline.workflow.VersionConflictException;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class WorkflowCommitIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();

    @Autowired
    private WorkflowCommitService commitService;

    @Autowired
    private WorkflowInstanceRepository instanceRepository;

    @Autowired
    private WorkflowEventStore eventStore;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private ArtifactRepository artifactRepository;

    @Test
    void createPersistsInstanceAndStartedEvent() {
        List<WorkflowEvent> events = commitService.create(
                "project-1", "TPL-v1.0", ActorRole.SYSTEM, "create-1", NOW, List.of());

        UUID workflowId = events.get(0).workflowId();
        WorkflowInstance instance = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(instance.state().name()).isEqualTo("REQUIREMENT_CLARIFYING");
        assertThat(instance.version()).isZero();
        assertThat(instance.templateVersion()).isEqualTo("TPL-v1.0");
        assertThat(eventStore.findAfter(workflowId, 0)).hasSize(1);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(1);
    }

    @Test
    void commitAppliesCommandWithEventsAndOutboxInOneTransaction() {
        UUID workflowId = createWorkflow();

        List<WorkflowEvent> committed = commitService.commit(
                workflowId,
                plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-1"),
                POLICY,
                List.of(outbox("outbox-1")),
                null);

        assertThat(committed).hasSize(1);
        WorkflowInstance instance = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(instance.state().name()).isEqualTo("WAITING_USER_CLARIFICATION");
        assertThat(instance.version()).isEqualTo(1);
        assertThat(eventStore.findAfter(workflowId, 0)).extracting(WorkflowEvent::sequence)
                .containsExactly(1L, 2L);
        assertThat(outboxRepository.findByIdempotencyKey("outbox-1")).isPresent();
        assertThat(outboxRepository.findByIdempotencyKey("outbox-1").orElseThrow().attempts()).isZero();
    }

    @Test
    void commitWritesArtifactRevisionTogetherWithStateTransition() {
        UUID workflowId = createWorkflow();
        commitService.commit(
                workflowId,
                plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-1"),
                POLICY,
                List.of(),
                null);

        commitService.commit(
                workflowId,
                plain(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS, ActorRole.PROJECT_MEMBER, 1, "cmd-2"),
                POLICY,
                List.of(outbox("outbox-2")),
                prdWrite("PRD-v1.0 草稿"));

        List<ArtifactRevision> revisions = artifactRepository.findRevisions("project-1", ArtifactType.PRD);
        assertThat(revisions).hasSize(1);
        assertThat(revisions.get(0).content()).isEqualTo("PRD-v1.0 草稿");
        assertThat(revisions.get(0).inputVersions())
                .containsEntry("requirementBaseline", "REQ-v1.0")
                .containsEntry("template", "TPL-v1.0");
        assertThat(artifactRepository.findArtifact("project-1", ArtifactType.PRD).orElseThrow().revisions())
                .hasSize(1);
    }

    @Test
    void failureWhileWritingArtifactRollsBackStateEventsAndOutbox() {
        UUID workflowId = createWorkflow();
        commitService.commit(
                workflowId,
                plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-1"),
                POLICY,
                List.of(),
                prdWrite("PRD-v1.0 草稿"));
        long eventsBefore = eventStore.latestSequence(workflowId);
        int outboxBefore = countOutbox();

        assertThatThrownBy(() -> commitService.commit(
                        workflowId,
                        plain(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS, ActorRole.PROJECT_MEMBER, 1, "cmd-2"),
                        POLICY,
                        List.of(outbox("outbox-2")),
                        prdWrite("重复版本的 PRD 草稿")))
                .isInstanceOf(DuplicateArtifactRevisionException.class);

        WorkflowInstance instance = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(instance.state().name()).isEqualTo("WAITING_USER_CLARIFICATION");
        assertThat(instance.version()).isEqualTo(1);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(eventsBefore);
        assertThat(countOutbox()).isEqualTo(outboxBefore);
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);
    }

    @Test
    void replayedCommandDoesNotAdvanceOrDuplicateOutbox() {
        UUID workflowId = createWorkflow();
        WorkflowCommand command = plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-replay");

        List<WorkflowEvent> first = commitService.commit(workflowId, command, POLICY, List.of(outbox("outbox-replay")), null);
        List<WorkflowEvent> replay = commitService.commit(workflowId, command, POLICY, List.of(outbox("outbox-replay")), null);

        assertThat(first).hasSize(1);
        assertThat(replay).isEmpty();
        assertThat(instanceRepository.findById(workflowId).orElseThrow().version()).isEqualTo(1);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(2);
        assertThat(countOutbox()).isEqualTo(1);
    }

    @Test
    void staleExpectedVersionIsRejected() {
        UUID workflowId = createWorkflow();
        commitService.commit(
                workflowId, plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-1"), POLICY,
                List.of(), null);

        assertThatThrownBy(() -> commitService.commit(
                        workflowId,
                        plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "cmd-stale"),
                        POLICY,
                        List.of(),
                        null))
                .isInstanceOf(VersionConflictException.class);
        assertThat(instanceRepository.findById(workflowId).orElseThrow().version()).isEqualTo(1);
    }

    @Test
    void concurrentCommitsWithSameExpectedVersionOnlyOneSucceeds() throws Exception {
        UUID workflowId = createWorkflow();
        CyclicBarrier barrier = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Callable<String> first = concurrentCommit(workflowId, "concurrent-1", barrier);
            Callable<String> second = concurrentCommit(workflowId, "concurrent-2", barrier);
            List<Future<String>> futures = List.of(pool.submit(first), pool.submit(second));
            String outcomeA = futures.get(0).get(20, TimeUnit.SECONDS);
            String outcomeB = futures.get(1).get(20, TimeUnit.SECONDS);

            assertThat(List.of(outcomeA, outcomeB)).containsExactlyInAnyOrder("ok", "conflict");
        } finally {
            pool.shutdownNow();
        }
        WorkflowInstance instance = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(instance.version()).isEqualTo(1);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(2);
    }

    @Test
    void restartKeepsCountersAndLoopLimits() {
        UUID workflowId = createWorkflow();
        commit(workflowId, 0, plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "s-1"));
        commit(workflowId, 1, plain(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS, ActorRole.PROJECT_MEMBER, 1, "s-2"));
        commit(workflowId, 2, plain(WorkflowCommandType.PROPOSE_BASELINE, ActorRole.SYSTEM, 2, "s-3"));
        commit(workflowId, 3, new WorkflowCommand.ConfirmBaseline(
                ActorRole.PRODUCT_DECISION_MAKER, 3, "s-4", NOW, null, "REQ-v1.0", FreezeReadiness.ready()));
        commit(workflowId, 4, new WorkflowCommand.RequestExpertConsultation(
                ActorRole.SYSTEM, 4, "s-5", NOW, null, ConsultationTrigger.PRE_DRAFT, "起草前会诊"));
        commit(workflowId, 5, plain(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM, 5, "s-6"));
        commit(workflowId, 6, new WorkflowCommand.RequestExpertConsultation(
                ActorRole.SYSTEM, 6, "s-7", NOW, null, ConsultationTrigger.PRE_SUBMIT, "提交前自检"));
        commit(workflowId, 7, plain(WorkflowCommandType.COMPLETE_EXPERT_CONSULTATION, ActorRole.SYSTEM, 7, "s-8"));

        WorkflowInstance reloaded = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(reloaded.state().name()).isEqualTo("PRD_DRAFTING");
        assertThat(reloaded.autoConsultations()).isEqualTo(2);
        assertThat(reloaded.version()).isEqualTo(8);

        assertThatThrownBy(() -> commitService.commit(
                        workflowId,
                        new WorkflowCommand.RequestExpertConsultation(
                                ActorRole.SYSTEM, 8, "s-9", NOW, null, ConsultationTrigger.PRE_DRAFT, "第三次会诊"),
                        POLICY,
                        List.of(),
                        null))
                .isInstanceOf(GuardViolationException.class)
                .satisfies(thrown -> assertThat(((GuardViolationException) thrown).code())
                        .isEqualTo("AUTO_CONSULTATION_LIMIT_REACHED"));
        WorkflowInstance unchanged = instanceRepository.findById(workflowId).orElseThrow();
        assertThat(unchanged.version()).isEqualTo(8);
        assertThat(unchanged.state().name()).isEqualTo("PRD_DRAFTING");
    }

    private Callable<String> concurrentCommit(UUID workflowId, String key, CyclicBarrier barrier) {
        return () -> {
            barrier.await(5, TimeUnit.SECONDS);
            try {
                commitService.commit(
                        workflowId,
                        plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, key),
                        POLICY,
                        List.of(),
                        null);
                return "ok";
            } catch (VersionConflictException e) {
                return "conflict";
            }
        };
    }

    private void commit(UUID workflowId, long expectedVersion, WorkflowCommand command) {
        commitService.commit(workflowId, command, POLICY, List.of(), null);
    }

    private UUID createWorkflow() {
        return commitService.create("project-1", "TPL-v1.0", ActorRole.SYSTEM, "create-" + UUID.randomUUID(), NOW, List.of())
                .get(0)
                .workflowId();
    }

    private int countOutbox() {
        Integer count = jdbcTemplate.queryForObject("SELECT count(*) FROM throughline.outbox_event", Integer.class);
        return count == null ? 0 : count;
    }

    private static WorkflowCommand plain(
            WorkflowCommandType type, ActorRole actor, long expectedVersion, String key) {
        return WorkflowCommand.plain(type, actor, expectedVersion, key, NOW, null);
    }

    private static OutboxRequest outbox(String key) {
        return new OutboxRequest(
                "WorkflowInstance", "wf-1", "PRD_DRAFT_REQUESTED", "{\"workflowId\":\"wf-1\"}", key, NOW);
    }

    private static ArtifactWrite prdWrite(String content) {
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
