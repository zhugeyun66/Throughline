package io.throughline.persistence.outbox;

import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.artifact.OutboxEvent;
import io.throughline.persistence.support.JsonCodec;
import java.util.Objects;

/**
 * Outbox 到应用层任务执行器的桥接：把 Agent 步骤任务交给应用层处理（技术方案 §12）。
 *
 * <p>投递次数取 Outbox 的领取次数，用于限制重复投递；处理器异常时任务标记为失败并可再次领取。
 * 本类不注册为 Spring Bean，由装配层（应用或测试配置）显式创建，避免在只使用持久化的场景里强制依赖应用层。
 */
public class AgentTaskOutboxHandler implements TypedOutboxHandler {

    private final JsonCodec jsonCodec;
    private final AgentTaskExecutor executor;

    public AgentTaskOutboxHandler(JsonCodec jsonCodec, AgentTaskExecutor executor) {
        this.jsonCodec = Objects.requireNonNull(jsonCodec, "jsonCodec");
        this.executor = Objects.requireNonNull(executor, "executor");
    }

    @Override
    public boolean supports(String eventType) {
        return AgentTaskType.fromEventType(eventType).isPresent();
    }

    @Override
    public void handle(OutboxEvent event) {
        AgentTaskPayload payload = jsonCodec.fromJson(event.payload(), AgentTaskPayload.class);
        executor.execute(payload.withDeliveryAttempt(Math.max(1, event.attempts())));
    }
}
