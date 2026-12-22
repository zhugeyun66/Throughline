package io.throughline.external;

/**
 * 外部 Agent 调用失败。
 *
 * <p>可恢复错误（超时、传输抖动、限流）由韧性层有限重试；鉴权失败、取消与不可恢复错误不重试。
 */
public class ExternalAgentException extends RuntimeException {

    /** 失败类型。 */
    public enum Kind {
        /** 调用超时。 */
        TIMEOUT,
        /** 调用被取消。 */
        CANCELLED,
        /** 传输或外部服务错误。 */
        TRANSPORT,
        /** 被限流。 */
        RATE_LIMITED,
        /** 鉴权或配置失效。 */
        AUTH,
        /** 不可恢复错误。 */
        UNRECOVERABLE,
        /** 没有稳定接口，需要人工交接包。 */
        MANUAL_REQUIRED
    }

    private final Kind kind;

    public ExternalAgentException(Kind kind, String message) {
        this(kind, message, null);
    }

    public ExternalAgentException(Kind kind, String message, Throwable cause) {
        super(message, cause);
        this.kind = kind;
    }

    public Kind kind() {
        return kind;
    }

    /** 是否可以重试。 */
    public boolean isRetryable() {
        return kind == Kind.TIMEOUT || kind == Kind.TRANSPORT || kind == Kind.RATE_LIMITED;
    }
}
