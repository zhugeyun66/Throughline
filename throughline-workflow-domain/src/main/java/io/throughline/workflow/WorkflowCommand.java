package io.throughline.workflow;

import java.time.Instant;
import java.util.Objects;

/**
 * 触发状态迁移的命令。
 *
 * <p>命令携带期望的工作流版本号和幂等键，避免重复点击、消息重投或 SSE 重连造成重复推进（技术方案 §6.1）。
 * 需要业务载荷的命令类型必须使用对应的专用记录，不能用 {@link #plain} 构造。
 */
public sealed interface WorkflowCommand {

    WorkflowCommandType type();

    ActorRole actor();

    /** 期望的乐观锁版本，必须等于实例当前版本。 */
    long expectedVersion();

    /** 幂等键：同一键重复提交不会重复推进。 */
    String idempotencyKey();

    /** 命令签发时间，同时作为事件时间。 */
    Instant issuedAt();

    /** 命令原因，可为空；取消命令必须提供。 */
    String reason();

    private static void validateCommon(ActorRole actor, long expectedVersion, String idempotencyKey, Instant issuedAt) {
        Objects.requireNonNull(actor, "actor");
        Objects.requireNonNull(issuedAt, "issuedAt");
        if (expectedVersion < 0) {
            throw new IllegalArgumentException("expectedVersion 不能为负数");
        }
        requireText(idempotencyKey, "idempotencyKey");
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }

    /** 构造不带业务载荷的命令。 */
    static WorkflowCommand plain(
            WorkflowCommandType type,
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason) {
        Objects.requireNonNull(type, "type");
        if (type.requiresPayload()) {
            throw new IllegalArgumentException(type + " 必须使用携带业务载荷的专用命令对象");
        }
        return new Plain(type, actor, expectedVersion, idempotencyKey, issuedAt, reason);
    }

    /** 不带业务载荷的命令。 */
    record Plain(
            WorkflowCommandType type,
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason) implements WorkflowCommand {

        public Plain {
            Objects.requireNonNull(type, "type");
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
        }
    }

    /** 用户确认冻结需求基线（高权限动作）。 */
    record ConfirmBaseline(
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason,
            String baselineVersion,
            FreezeReadiness readiness) implements WorkflowCommand {

        public ConfirmBaseline {
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
            requireText(baselineVersion, "baselineVersion");
            Objects.requireNonNull(readiness, "readiness");
        }

        @Override
        public WorkflowCommandType type() {
            return WorkflowCommandType.CONFIRM_BASELINE;
        }
    }

    /** 发起产品需求专家咨询。 */
    record RequestExpertConsultation(
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason,
            ConsultationTrigger trigger,
            String topic) implements WorkflowCommand {

        public RequestExpertConsultation {
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
            Objects.requireNonNull(trigger, "trigger");
            requireText(topic, "topic");
        }

        @Override
        public WorkflowCommandType type() {
            return WorkflowCommandType.REQUEST_EXPERT_CONSULTATION;
        }
    }

    /** 评审确认满足验收条件。 */
    record ReviewAccepted(
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason,
            AcceptanceReadiness readiness) implements WorkflowCommand {

        public ReviewAccepted {
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
            Objects.requireNonNull(readiness, "readiness");
        }

        @Override
        public WorkflowCommandType type() {
            return WorkflowCommandType.REVIEW_ACCEPTED;
        }
    }

    /** 不可恢复的技术失败。 */
    record FailWorkflow(
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason,
            String errorCode,
            String message) implements WorkflowCommand {

        public FailWorkflow {
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
            requireText(errorCode, "errorCode");
            requireText(message, "message");
        }

        @Override
        public WorkflowCommandType type() {
            return WorkflowCommandType.FAIL_WORKFLOW;
        }
    }

    /** 导出 Markdown PRD（高权限动作）。 */
    record ExportPrd(
            ActorRole actor,
            long expectedVersion,
            String idempotencyKey,
            Instant issuedAt,
            String reason,
            String prdVersion) implements WorkflowCommand {

        public ExportPrd {
            validateCommon(actor, expectedVersion, idempotencyKey, issuedAt);
            requireText(prdVersion, "prdVersion");
        }

        @Override
        public WorkflowCommandType type() {
            return WorkflowCommandType.EXPORT_PRD;
        }
    }
}