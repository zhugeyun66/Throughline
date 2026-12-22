package io.throughline.application.fake;

import java.util.Objects;

/**
 * 脚本化的一次 Agent 响应：可回放、可注入失败。
 *
 * @param kind    响应类型
 * @param payload JSON 载荷，仅 {@link Kind#JSON} 使用
 * @param message 失败说明
 */
public record ScriptedReply(Kind kind, String payload, String message) {

    /** 响应类型。 */
    public enum Kind {
        /** 返回 JSON 载荷。 */
        JSON,
        /** 调用超时。 */
        TIMEOUT,
        /** 传输错误。 */
        TRANSPORT_ERROR,
        /** 调用被取消。 */
        CANCELLED
    }

    public ScriptedReply {
        Objects.requireNonNull(kind, "kind");
        if (kind == Kind.JSON && (payload == null || payload.isBlank())) {
            throw new IllegalArgumentException("JSON 响应必须提供载荷");
        }
    }

    public static ScriptedReply json(String payload) {
        return new ScriptedReply(Kind.JSON, payload, null);
    }

    public static ScriptedReply timeout(String message) {
        return new ScriptedReply(Kind.TIMEOUT, null, message);
    }

    public static ScriptedReply transportError(String message) {
        return new ScriptedReply(Kind.TRANSPORT_ERROR, null, message);
    }

    public static ScriptedReply cancelled(String message) {
        return new ScriptedReply(Kind.CANCELLED, null, message);
    }
}
