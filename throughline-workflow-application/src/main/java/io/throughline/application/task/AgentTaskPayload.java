package io.throughline.application.task;

import io.throughline.application.port.OutboxTaskRequest;
import io.throughline.application.support.Json;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 后台任务载荷：一次 Agent 步骤的调度信息。
 *
 * <p>载荷只包含调度所需的标识与少量上下文，不包含完整产物正文；
 * 步骤执行时按版本从业务库读取，避免大文档重复序列化（技术方案 §9.4）。
 *
 * @param type            任务类型
 * @param workflowId      工作流标识
 * @param projectId       项目标识
 * @param stepKey         步骤键，用于生成确定性的命令与运行幂等键
 * @param phase           阶段补充信息（咨询触发点或结构检查阶段）
 * @param topic           咨询主题
 * @param question        咨询问题
 * @param structureIssues 结构检查返回的问题
 * @param deliveryAttempt 第几次投递（Outbox 领取次数）
 * @param idempotencyKey  任务幂等键
 */
public record AgentTaskPayload(
        AgentTaskType type,
        UUID workflowId,
        String projectId,
        String stepKey,
        String phase,
        String topic,
        String question,
        List<String> structureIssues,
        int deliveryAttempt,
        String idempotencyKey) {

    public AgentTaskPayload {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(projectId, "projectId");
        requireText(stepKey, "stepKey");
        structureIssues = structureIssues == null ? List.of() : List.copyOf(structureIssues);
        if (deliveryAttempt < 1) {
            throw new IllegalArgumentException("deliveryAttempt 必须 >= 1");
        }
        requireText(idempotencyKey, "idempotencyKey");
    }

    /** 构造首次投递的任务载荷。 */
    public static AgentTaskPayload of(
            AgentTaskType type, UUID workflowId, String projectId, String stepKey, String idempotencyKey) {
        return new AgentTaskPayload(type, workflowId, projectId, stepKey, null, null, null, List.of(), 1, idempotencyKey);
    }

    /** 补充阶段、主题、问题与结构问题。 */
    public AgentTaskPayload withContext(String newPhase, String newTopic, String newQuestion, List<String> issues) {
        return new AgentTaskPayload(
                type, workflowId, projectId, stepKey, newPhase, newTopic, newQuestion,
                issues == null ? List.of() : List.copyOf(issues), deliveryAttempt, idempotencyKey);
    }

    /** 记录第几次投递。 */
    public AgentTaskPayload withDeliveryAttempt(int attempt) {
        return new AgentTaskPayload(
                type, workflowId, projectId, stepKey, phase, topic, question, structureIssues, attempt, idempotencyKey);
    }

    /** 序列化为 JSON。 */
    public String toJson() {
        return Json.toJson(this);
    }

    /** 从 JSON 还原。 */
    public static AgentTaskPayload fromJson(String json) {
        return Json.fromJson(json, AgentTaskPayload.class);
    }

    /** 转成与状态迁移同事务提交的 Outbox 任务请求。 */
    public OutboxTaskRequest toOutboxRequest(Instant now) {
        return new OutboxTaskRequest(
                "WorkflowInstance", workflowId.toString(), type.eventType(), toJson(), idempotencyKey, now);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
