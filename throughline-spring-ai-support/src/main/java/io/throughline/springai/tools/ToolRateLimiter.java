package io.throughline.springai.tools;

/**
 * 工具限流端口：按「操作人 + 工具」维度限制窗口内调用次数。
 */
public interface ToolRateLimiter {

    /** 消耗一次调用额度；超限返回 false。 */
    boolean tryAcquire(String actorId, String toolName);
}
