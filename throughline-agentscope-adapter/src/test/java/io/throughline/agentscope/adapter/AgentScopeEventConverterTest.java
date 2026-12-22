package io.throughline.agentscope.adapter;

import static org.assertj.core.api.Assertions.assertThat;

import io.agentscope.core.event.AgentEventType;
import io.agentscope.core.event.AgentStartEvent;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/**
 * 运行事件转换：模型私有思维链不落库（技术方案 §9.4）。
 */
class AgentScopeEventConverterTest {

    @Test
    void privateReasoningEventsAreDropped() {
        assertThat(AgentScopeEventConverter.isPrivateReasoning(AgentEventType.THINKING_BLOCK_START)).isTrue();
        assertThat(AgentScopeEventConverter.isPrivateReasoning(AgentEventType.THINKING_BLOCK_DELTA)).isTrue();
        assertThat(AgentScopeEventConverter.isPrivateReasoning(AgentEventType.THINKING_BLOCK_END)).isTrue();
        assertThat(AgentScopeEventConverter.isPrivateReasoning(AgentEventType.AGENT_START)).isFalse();
        assertThat(AgentScopeEventConverter.isPrivateReasoning(null)).isFalse();
        assertThat(AgentScopeEventConverter.convert(null)).isEmpty();
    }

    @Test
    void visibleEventsAreConverted() {
        AgentStartEvent event = new AgentStartEvent(
                "event-1", "2026-12-22T00:00:00Z", "session-1", "reply-1", "prd-author", "assistant");

        RunEvent converted = AgentScopeEventConverter.convert(event).orElseThrow();

        assertThat(converted.eventId()).isEqualTo("event-1");
        assertThat(converted.type()).isEqualTo("AGENT_START");
        assertThat(converted.occurredAt()).isEqualTo(Instant.parse("2026-12-22T00:00:00Z"));
        assertThat(converted.payload()).contains("session-1");
    }

    @Test
    void unparsableTimestampFallsBackToEpoch() {
        AgentStartEvent event = new AgentStartEvent(
                "event-2", "not-a-timestamp", "session-1", "reply-1", "prd-author", "assistant");

        assertThat(AgentScopeEventConverter.convert(event).orElseThrow().occurredAt()).isEqualTo(Instant.EPOCH);
    }
}
