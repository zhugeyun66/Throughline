package io.throughline.application.task;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.port.OutboxTaskRequest;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 后台任务载荷：只带调度信息，序列化后可回放。
 */
class AgentTaskPayloadTest {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final UUID WORKFLOW_ID = UUID.randomUUID();

    @Test
    void payloadRoundTripsThroughJson() {
        AgentTaskPayload payload = AgentTaskPayload.of(
                        AgentTaskType.EXPERT_CONSULTATION, WORKFLOW_ID, "project-1", "expert-consultation", "task-1")
                .withContext("PRE_DRAFT", "起草前会诊", "核心流程是否完整？", List.of("SECTION_EMPTY：章节为空"));

        AgentTaskPayload restored = AgentTaskPayload.fromJson(payload.toJson());

        assertThat(restored).isEqualTo(payload);
        assertThat(restored.phase()).isEqualTo("PRE_DRAFT");
        assertThat(restored.topic()).isEqualTo("起草前会诊");
        assertThat(restored.structureIssues()).containsExactly("SECTION_EMPTY：章节为空");
        assertThat(restored.deliveryAttempt()).isEqualTo(1);
    }

    @Test
    void outboxRequestCarriesEventTypeAndIdempotencyKey() {
        AgentTaskPayload payload = AgentTaskPayload.of(
                AgentTaskType.PRD_REVIEW, WORKFLOW_ID, "project-1", "prd-review", "task-2");

        OutboxTaskRequest request = payload.toOutboxRequest(NOW);

        assertThat(request.eventType()).isEqualTo("AGENT_TASK_PRD_REVIEW");
        assertThat(request.aggregateType()).isEqualTo("WorkflowInstance");
        assertThat(request.aggregateId()).isEqualTo(WORKFLOW_ID.toString());
        assertThat(request.idempotencyKey()).isEqualTo("task-2");
        assertThat(AgentTaskPayload.fromJson(request.payload())).isEqualTo(payload);
    }

    @Test
    void deliveryAttemptIsTracked() {
        AgentTaskPayload payload = AgentTaskPayload.of(
                        AgentTaskType.PRD_DRAFTING, WORKFLOW_ID, "project-1", "prd-drafting", "task-3")
                .withDeliveryAttempt(3);

        assertThat(payload.deliveryAttempt()).isEqualTo(3);
        assertThat(payload.withDeliveryAttempt(4).deliveryAttempt()).isEqualTo(4);
    }

    @Test
    void eventTypeMapsBackToTaskType() {
        assertThat(AgentTaskType.fromEventType("AGENT_TASK_STRUCTURE_VALIDATION"))
                .contains(AgentTaskType.STRUCTURE_VALIDATION);
        assertThat(AgentTaskType.fromEventType("UNKNOWN")).isEmpty();
        assertThat(AgentTaskType.PRD_REVISION.eventType()).isEqualTo("AGENT_TASK_PRD_REVISION");
    }

    @Test
    void payloadValidatesRequiredFields() {
        assertThatThrownBy(() -> AgentTaskPayload.of(
                        AgentTaskType.PRD_REVIEW, WORKFLOW_ID, "project-1", " ", "task-4"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> AgentTaskPayload.of(
                        AgentTaskType.PRD_REVIEW, WORKFLOW_ID, "project-1", "prd-review", "task-5")
                .withDeliveryAttempt(0))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
