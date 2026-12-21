package io.throughline.artifact;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 一次 Agent 调用：角色、输入摘要、输出摘要、成本、状态和错误（技术方案 §5.1）。
 *
 * <p>每次运行使用统一 {@code traceId + workflowId + agentRunId} 串联；这里保存业务摘要，不保存模型私有思维链。
 */
public record AgentRun(
        UUID runId,
        Role role,
        String idempotencyKey,
        Map<String, String> inputVersions,
        String inputSummary,
        String outputSummary,
        Status status,
        String errorCode,
        String errorMessage,
        long inputTokens,
        long outputTokens,
        BigDecimal cost,
        Instant createdAt,
        Instant startedAt,
        Instant finishedAt) {

    public enum Role {
        REQUIREMENT_ANALYST,
        PRODUCT_DESIGN_ADVISOR,
        PRD_AUTHOR,
        PRD_REVIEWER,
        PRODUCT_EXPERT
    }

    public enum Status {
        PENDING,
        RUNNING,
        SUCCEEDED,
        FAILED,
        CANCELLED,
        TIMED_OUT
    }

    public AgentRun {
        Objects.requireNonNull(runId, "runId");
        Objects.requireNonNull(role, "role");
        Texts.requireText(idempotencyKey, "idempotencyKey");
        inputVersions = inputVersions == null ? Map.of() : Map.copyOf(inputVersions);
        Objects.requireNonNull(status, "status");
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("Token 数不能为负数");
        }
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static AgentRun pending(
            UUID runId,
            Role role,
            String idempotencyKey,
            Map<String, String> inputVersions,
            String inputSummary,
            Instant now) {
        return new AgentRun(
                runId, role, idempotencyKey, inputVersions, inputSummary, null,
                Status.PENDING, null, null, 0, 0, null, now, null, null);
    }

    public AgentRun start(Instant now) {
        requireStatus(Status.PENDING);
        return with(Status.RUNNING, null, null, outputSummary, inputTokens, outputTokens, cost, now, null);
    }

    public AgentRun succeed(String outputSummary, long inputTokens, long outputTokens, BigDecimal cost, Instant now) {
        requireStatus(Status.RUNNING);
        Objects.requireNonNull(outputSummary, "outputSummary");
        return with(Status.SUCCEEDED, null, null, outputSummary, inputTokens, outputTokens, cost, now, now);
    }

    public AgentRun fail(String errorCode, String errorMessage, Instant now) {
        requireNotFinished();
        Texts.requireText(errorCode, "errorCode");
        Texts.requireText(errorMessage, "errorMessage");
        return with(Status.FAILED, errorCode, errorMessage, outputSummary, inputTokens, outputTokens, cost, now, now);
    }

    public AgentRun cancel(Instant now) {
        if (isFinished()) {
            throw new IllegalStateException("运行已结束，当前状态：" + status);
        }
        return with(Status.CANCELLED, null, null, outputSummary, inputTokens, outputTokens, cost, now, now);
    }

    public AgentRun timeout(Instant now) {
        requireNotFinished();
        return with(Status.TIMED_OUT, null, null, outputSummary, inputTokens, outputTokens, cost, now, now);
    }

    public boolean isFinished() {
        return status == Status.SUCCEEDED
                || status == Status.FAILED
                || status == Status.CANCELLED
                || status == Status.TIMED_OUT;
    }

    private void requireStatus(Status expected) {
        if (status != expected) {
            throw new IllegalStateException("期望状态 " + expected + "，当前状态：" + status);
        }
    }

    private void requireNotFinished() {
        if (status != Status.PENDING && status != Status.RUNNING) {
            throw new IllegalStateException("运行已结束，当前状态：" + status);
        }
    }

    private AgentRun with(
            Status newStatus,
            String newErrorCode,
            String newErrorMessage,
            String newOutputSummary,
            long newInputTokens,
            long newOutputTokens,
            BigDecimal newCost,
            Instant now,
            Instant newFinishedAt) {
        Objects.requireNonNull(now, "now");
        Instant started = newStatus == Status.RUNNING ? now : startedAt;
        return new AgentRun(
                runId, role, idempotencyKey, inputVersions, inputSummary, newOutputSummary,
                newStatus, newErrorCode, newErrorMessage, newInputTokens, newOutputTokens, newCost,
                createdAt, started, newFinishedAt);
    }
}