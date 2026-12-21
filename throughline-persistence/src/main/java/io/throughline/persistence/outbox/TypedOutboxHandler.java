package io.throughline.persistence.outbox;

import io.throughline.artifact.OutboxEvent;

/**
 * Outbox 事件处理器：声明支持的事件类型，并执行处理。
 *
 * <p>处理器可能被重复调用（租约超时、崩溃恢复），因此副作用必须幂等。
 */
public interface TypedOutboxHandler {

    boolean supports(String eventType);

    void handle(OutboxEvent event);
}