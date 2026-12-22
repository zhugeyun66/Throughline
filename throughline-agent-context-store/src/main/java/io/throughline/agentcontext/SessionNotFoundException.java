package io.throughline.agentcontext;

/**
 * 会话不存在。
 */
public final class SessionNotFoundException extends RuntimeException {

    public SessionNotFoundException(String sessionId) {
        super("Agent 会话不存在：" + sessionId);
    }
}
