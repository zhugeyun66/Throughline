package io.throughline.persistence.outbox;

import io.throughline.artifact.OutboxEvent;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Outbox Worker：通过租约领取任务并幂等消费（技术方案 §12）。
 *
 * <p>处理器的副作用必须幂等：崩溃或租约超时后任务会被重新领取。处理器异常时任务标记为失败，
 * 之后可再次领取。
 */
@Component
public class OutboxWorker {

    private final OutboxRepository repository;
    private final List<TypedOutboxHandler> handlers;
    private final Duration leaseDuration;
    private final Clock clock;

    @Autowired
    public OutboxWorker(OutboxRepository repository, ObjectProvider<TypedOutboxHandler> handlers, Clock clock) {
        this(repository, handlers.orderedStream().toList(), Duration.ofMinutes(5), clock);
    }

    public OutboxWorker(
            OutboxRepository repository,
            List<TypedOutboxHandler> handlers,
            Duration leaseDuration,
            Clock clock) {
        this.repository = Objects.requireNonNull(repository, "repository");
        this.handlers = List.copyOf(handlers);
        this.leaseDuration = Objects.requireNonNull(leaseDuration, "leaseDuration");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /** 是否装配了任务处理器；未配置任何连接器或演示 Agent 时为空。 */
    public boolean hasHandlers() {
        return !handlers.isEmpty();
    }

    /** 领取并处理下一个任务；没有可处理任务时返回空。 */
    public Optional<ProcessOutcome> processNext(String workerId) {
        Objects.requireNonNull(workerId, "workerId");
        Optional<OutboxEvent> claimed = repository.claimNext(workerId, clock.instant(), leaseDuration);
        if (claimed.isEmpty()) {
            return Optional.empty();
        }
        OutboxEvent event = claimed.get();
        try {
            handlerFor(event).handle(event);
            repository.markProcessed(event.eventId(), clock.instant());
            return Optional.of(ProcessOutcome.success(event));
        } catch (RuntimeException e) {
            String message = e.getMessage() == null ? e.getClass().getName() : e.getMessage();
            repository.markFailed(event.eventId(), message);
            return Optional.of(ProcessOutcome.failure(event, message));
        }
    }

    private TypedOutboxHandler handlerFor(OutboxEvent event) {
        return handlers.stream()
                .filter(handler -> handler.supports(event.eventType()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("没有处理器支持事件类型：" + event.eventType()));
    }
}
