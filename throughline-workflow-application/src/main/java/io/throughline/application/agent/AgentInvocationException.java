package io.throughline.application.agent;

/**
 * Agent 调用失败：超时、取消、传输错误、不可恢复错误或等待人工导入。
 *
 * <p>可恢复错误不改变工作流状态，由当前步骤重试或由 Worker 重新领取任务（技术方案 §5.3、§12）；
 * 取消、不可恢复错误与等待人工交接不重试。
 */
public final class AgentInvocationException extends RuntimeException {

    /** 失败类型。 */
    public enum Kind {
        /** 调用超时。 */
        TIMEOUT,
        /** 调用被取消。 */
        CANCELLED,
        /** 传输或外部服务错误。 */
        TRANSPORT,
        /** 不可恢复错误：鉴权失效、配置错误或熔断，重试无意义。 */
        UNRECOVERABLE,
        /** 没有稳定接口，已导出交接包，等待人工导入结果。 */
        MANUAL_REQUIRED
    }

    private final Kind kind;

    private AgentInvocationException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public static AgentInvocationException timeout(String message) {
        return new AgentInvocationException(Kind.TIMEOUT, message, null);
    }

    public static AgentInvocationException cancelled(String message) {
        return new AgentInvocationException(Kind.CANCELLED, message, null);
    }

    public static AgentInvocationException transport(String message, Throwable cause) {
        return new AgentInvocationException(Kind.TRANSPORT, message, cause);
    }

    public static AgentInvocationException unrecoverable(String message, Throwable cause) {
        return new AgentInvocationException(Kind.UNRECOVERABLE, message, cause);
    }

    public static AgentInvocationException manualRequired(String message) {
        return new AgentInvocationException(Kind.MANUAL_REQUIRED, message, null);
    }

    public Kind kind() {
        return kind;
    }

    /** 只有超时与传输错误可重试。 */
    public boolean isRetryable() {
        return kind == Kind.TIMEOUT || kind == Kind.TRANSPORT;
    }
}
