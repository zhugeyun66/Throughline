package io.throughline.agentscope.adapter;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.agentscope.core.event.AgentEvent;
import io.agentscope.core.event.AgentEventType;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Optional;

/**
 * AgentScope 运行事件转换（技术方案 §9.2、§9.4）。
 *
 * <p>只转换形成业务结果所需的事件：模型私有思维链（{@code THINKING_BLOCK_*}）一律丢弃，
 * 平台不保存模型私有推理。
 */
public final class AgentScopeEventConverter {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private AgentScopeEventConverter() {
    }

    /** 转换事件；私有推理事件返回空。 */
    public static Optional<RunEvent> convert(AgentEvent event) {
        if (event == null || isPrivateReasoning(event.getType())) {
            return Optional.empty();
        }
        return Optional.of(new RunEvent(
                event.getId(), event.getType().name(), occurredAt(event.getCreatedAt()), toJson(event)));
    }

    /** 是否属于模型私有思维链。 */
    public static boolean isPrivateReasoning(AgentEventType type) {
        if (type == null) {
            return false;
        }
        return switch (type) {
            case THINKING_BLOCK_START, THINKING_BLOCK_DELTA, THINKING_BLOCK_END -> true;
            default -> false;
        };
    }

    private static Instant occurredAt(String createdAt) {
        if (createdAt == null || createdAt.isBlank()) {
            return Instant.EPOCH;
        }
        try {
            return Instant.parse(createdAt);
        } catch (RuntimeException ignored) {
            try {
                return OffsetDateTime.parse(createdAt).toInstant();
            } catch (RuntimeException alsoIgnored) {
                return Instant.EPOCH;
            }
        }
    }

    private static String toJson(AgentEvent event) {
        try {
            return MAPPER.writeValueAsString(event);
        } catch (Exception e) {
            return "{\"type\":\"" + event.getType().name() + "\"}";
        }
    }
}
