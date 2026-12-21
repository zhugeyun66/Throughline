package io.throughline.workflow;

import java.time.Instant;
import java.util.UUID;

/**
 * 只追加的工作流事件：状态迁移、命令和审计信息。
 *
 * @param sequence           实例内单调递增序号，用于 SSE 补取与去重
 * @param workflowId         工作流实例标识
 * @param type               事件类型
 * @param fromState          迁移前状态，创建事件为 {@code null}
 * @param toState            迁移后状态
 * @param command            触发命令，创建事件为 {@code null}
 * @param actor              触发角色
 * @param idempotencyKey     命令幂等键
 * @param reason             命令原因，可为空
 * @param manualOverrideCode 人工越过自动循环上限时记录的门禁编码，否则为空
 * @param versionAfter       事件提交后的乐观锁版本
 * @param occurredAt         事件时间（取命令签发时间）
 */
public record WorkflowEvent(
        long sequence,
        UUID workflowId,
        WorkflowEventType type,
        WorkflowState fromState,
        WorkflowState toState,
        WorkflowCommandType command,
        ActorRole actor,
        String idempotencyKey,
        String reason,
        String manualOverrideCode,
        long versionAfter,
        Instant occurredAt) {
}