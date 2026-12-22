package io.throughline.agentscope.adapter;

import java.time.Instant;
import java.util.Objects;

/**
 * 平台侧的运行事件：AgentScope 事件转换后的可持久化形式。
 *
 * @param eventId    事件标识
 * @param type       事件类型
 * @param occurredAt 发生时间
 * @param payload    事件载荷（JSON）
 */
public record RunEvent(String eventId, String type, Instant occurredAt, String payload) {

    public RunEvent {
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        Objects.requireNonNull(occurredAt, "occurredAt");
    }
}
