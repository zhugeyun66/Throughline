package io.throughline.agentcontext;

/**
 * 会话已关闭或归档，不能再追加上下文。
 */
public final class SessionClosedException extends RuntimeException {

    public SessionClosedException(String sessionId, SessionStatus status) {
        super("会话 " + sessionId + " 当前状态为 " + status + "，不能再追加上下文");
    }
}
