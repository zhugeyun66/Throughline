package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.persistence.workflow.WorkflowCommitService;
import io.throughline.persistence.workflow.WorkflowEventPublisher;
import io.throughline.persistence.workflow.WorkflowEventStore;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowCommand;
import io.throughline.workflow.WorkflowCommandType;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowEventType;
import io.throughline.workflow.WorkflowPolicy;
import io.throughline.workflow.WorkflowState;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

@Import(WorkflowEventStreamIT.CapturingPublisherConfig.class)
class WorkflowEventStreamIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();

    @Autowired
    private WorkflowCommitService commitService;

    @Autowired
    private WorkflowEventStore eventStore;

    @Autowired
    private CapturingPublisher publisher;

    @BeforeEach
    void resetPublisher() {
        publisher.published.clear();
    }

    @Test
    void eventsAreContiguousAndCatchUpResumesAfterSequence() {
        UUID workflowId = create();
        commit(workflowId, plain(WorkflowCommandType.REQUEST_CLARIFICATION, ActorRole.SYSTEM, 0, "e-1"));
        commit(workflowId, plain(WorkflowCommandType.SUBMIT_CLARIFICATION_ANSWERS, ActorRole.PROJECT_MEMBER, 1, "e-2"));
        commit(workflowId, plain(WorkflowCommandType.PROPOSE_BASELINE, ActorRole.SYSTEM, 2, "e-3"));

        List<WorkflowEvent> all = eventStore.findAfter(workflowId, 0);
        List<WorkflowEvent> tail = eventStore.findAfter(workflowId, 2);
        List<WorkflowEvent> reconnected = eventStore.findAfter(workflowId, 2);

        assertThat(all).extracting(WorkflowEvent::sequence).containsExactly(1L, 2L, 3L, 4L);
        assertThat(tail).extracting(WorkflowEvent::sequence).containsExactly(3L, 4L);
        assertThat(reconnected).isEqualTo(tail);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(4);
        assertThat(eventStore.findAfter(workflowId, 4)).isEmpty();
        assertThat(publisher.published).extracting(WorkflowEvent::sequence).containsExactly(1L, 2L, 3L, 4L);
    }

    @Test
    void eventPayloadRoundTripsIncludingReasonAndStates() {
        UUID workflowId = create();
        commitService.commit(
                workflowId,
                WorkflowCommand.plain(
                        WorkflowCommandType.CANCEL_WORKFLOW, ActorRole.PROJECT_MEMBER, 0, "e-cancel", NOW, "需求取消"),
                POLICY,
                List.of(),
                null);

        List<WorkflowEvent> events = eventStore.findAfter(workflowId, 0);
        WorkflowEvent last = events.get(events.size() - 1);

        assertThat(last.workflowId()).isEqualTo(workflowId);
        assertThat(last.type()).isEqualTo(WorkflowEventType.STATE_TRANSITIONED);
        assertThat(last.fromState()).isEqualTo(WorkflowState.REQUIREMENT_CLARIFYING);
        assertThat(last.toState()).isEqualTo(WorkflowState.CANCELLED);
        assertThat(last.command()).isEqualTo(WorkflowCommandType.CANCEL_WORKFLOW);
        assertThat(last.actor()).isEqualTo(ActorRole.PROJECT_MEMBER);
        assertThat(last.reason()).isEqualTo("需求取消");
        assertThat(last.manualOverrideCode()).isNull();
        assertThat(last.versionAfter()).isEqualTo(1);
        assertThat(last.occurredAt()).isEqualTo(NOW);
    }

    @Test
    void rejectedCommandPublishesNothingAndWritesNoEvent() {
        UUID workflowId = create();
        int publishedBefore = publisher.published.size();

        try {
            commitService.commit(
                    workflowId,
                    plain(WorkflowCommandType.SUBMIT_PRD_DRAFT, ActorRole.SYSTEM, 0, "e-illegal"),
                    POLICY,
                    List.of(),
                    null);
        } catch (RuntimeException ignored) {
            // 非法迁移被拒绝
        }

        assertThat(publisher.published).hasSize(publishedBefore);
        assertThat(eventStore.latestSequence(workflowId)).isEqualTo(1);
    }

    private void commit(UUID workflowId, WorkflowCommand command) {
        commitService.commit(workflowId, command, POLICY, List.of(), null);
    }

    private UUID create() {
        return commitService.create("project-1", "TPL-v1.0", ActorRole.SYSTEM, "create-" + UUID.randomUUID(), NOW, List.of())
                .get(0)
                .workflowId();
    }

    private static WorkflowCommand plain(
            WorkflowCommandType type, ActorRole actor, long expectedVersion, String key) {
        return WorkflowCommand.plain(type, actor, expectedVersion, key, NOW, null);
    }

    @TestConfiguration
    static class CapturingPublisherConfig {

        @Bean
        CapturingPublisher capturingPublisher() {
            return new CapturingPublisher();
        }
    }

    static class CapturingPublisher implements WorkflowEventPublisher {

        final List<WorkflowEvent> published = new CopyOnWriteArrayList<>();

        @Override
        public void publish(List<WorkflowEvent> committedEvents) {
            published.addAll(committedEvents);
        }
    }
}
