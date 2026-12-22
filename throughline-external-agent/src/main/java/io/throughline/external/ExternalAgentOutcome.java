package io.throughline.external;

import java.time.Duration;
import java.util.Objects;

/**
 * 一次外部调用的最终结果：只有成功才带响应；失败必须落到明确终态，不留“运行中”伪状态
 * （技术方案 §11.2）。
 *
 * @param status       结果状态
 * @param response     成功时的原始响应
 * @param attempts     实际尝试次数
 * @param errorCode    失败编码
 * @param errorMessage 失败说明
 * @param elapsed      总耗时
 */
public record ExternalAgentOutcome(
        Status status,
        ExternalAgentResponse response,
        int attempts,
        String errorCode,
        String errorMessage,
        Duration elapsed) {

    /** 结果状态。 */
    public enum Status {
        /** 调用成功，响应待契约校验。 */
        SUCCEEDED,
        /** 超时。 */
        TIMED_OUT,
        /** 被取消。 */
        CANCELLED,
        /** 可恢复失败（重试耗尽）。 */
        FAILED_RETRYABLE,
        /** 不可恢复失败。 */
        FAILED_UNRECOVERABLE,
        /** 没有稳定接口，等待人工交接包导入。 */
        MANUAL_REQUIRED,
        /** 熔断器打开，未发起调用。 */
        CIRCUIT_OPEN
    }

    public ExternalAgentOutcome {
        Objects.requireNonNull(status, "status");
        elapsed = elapsed == null ? Duration.ZERO : elapsed;
    }

    public boolean succeeded() {
        return status == Status.SUCCEEDED;
    }

    /** 供 AgentRun 记录的错误编码。 */
    public String agentErrorCode() {
        return switch (status) {
            case SUCCEEDED -> null;
            case TIMED_OUT -> "EXTERNAL_AGENT_TIMEOUT";
            case CANCELLED -> "EXTERNAL_AGENT_CANCELLED";
            case FAILED_RETRYABLE -> "EXTERNAL_AGENT_RETRY_EXHAUSTED";
            case FAILED_UNRECOVERABLE -> "EXTERNAL_AGENT_UNRECOVERABLE";
            case MANUAL_REQUIRED -> "EXTERNAL_AGENT_MANUAL_REQUIRED";
            case CIRCUIT_OPEN -> "EXTERNAL_AGENT_CIRCUIT_OPEN";
        };
    }
}
