package io.throughline.web.api.sse;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.throughline.application.port.CommittedEventPublisher;
import io.throughline.application.port.WorkflowEventStream;
import io.throughline.web.api.dto.WorkflowResponses;
import io.throughline.web.api.query.WorkflowQueryService;
import io.throughline.workflow.WorkflowEvent;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * SSE 事件中心：事务提交后把已提交事件推给订阅者（技术方案 §14.2）。
 *
 * <p>连接建立时先按序号补取历史事件，之后推送增量；前端按事件序号去重。
 * 事件只表达可观察进度，不包含模型私有思维链或完整提示词。
 */
@Component
public class SseEventHub implements CommittedEventPublisher {

    /** SSE 连接超时。 */
    private static final long TIMEOUT_MILLIS = 30 * 60 * 1000L;

    private final Map<UUID, List<SseEmitter>> subscribers = new ConcurrentHashMap<>();
    private final Counter subscribeCounter;
    private final Counter replayedEventsCounter;
    private final Counter publishedEventsCounter;

    public SseEventHub(MeterRegistry metrics) {
        this.subscribeCounter = Counter.builder("throughline.sse.subscribes").register(metrics);
        this.replayedEventsCounter = Counter.builder("throughline.sse.replayed_events").register(metrics);
        this.publishedEventsCounter = Counter.builder("throughline.sse.published_events").register(metrics);
        Gauge.builder("throughline.sse.subscribers", this, SseEventHub::totalSubscribers).register(metrics);
    }

    /** 订阅工作流事件；先补取 {@code afterSequence} 之后的历史事件。 */
    public SseEmitter subscribe(UUID workflowId, long afterSequence, WorkflowEventStream stream) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
        List<SseEmitter> emitters =
                subscribers.computeIfAbsent(workflowId, key -> new CopyOnWriteArrayList<>());
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(error -> emitters.remove(emitter));
        subscribeCounter.increment();
        List<WorkflowEvent> missed = stream.findAfter(workflowId, afterSequence);
        if (!missed.isEmpty()) {
            replayedEventsCounter.increment(missed.size());
        }
        missed.forEach(event -> send(emitter, event));
        if (missed.isEmpty()) {
            // 没有可补取事件时也立即写一条 SSE 注释，冲刷响应头，让浏览器 EventSource 进入 open 状态
            sendComment(emitter, "connected");
        }
        return emitter;
    }

    @Override
    public void publish(List<WorkflowEvent> committedEvents) {
        for (WorkflowEvent event : committedEvents) {
            publishedEventsCounter.increment();
            for (SseEmitter emitter : subscribers.getOrDefault(event.workflowId(), List.of())) {
                send(emitter, event);
            }
        }
    }

    /** 当前所有工作流的 SSE 订阅连接总数（用于可观测性指标）。 */
    public int totalSubscribers() {
        return subscribers.values().stream().mapToInt(List::size).sum();
    }

    /** 当前订阅连接数。 */
    public int subscriberCount(UUID workflowId) {
        return subscribers.getOrDefault(workflowId, List.of()).size();
    }

    private void sendComment(SseEmitter emitter, String comment) {
        try {
            emitter.send(SseEmitter.event().comment(comment));
        } catch (IOException | IllegalStateException e) {
            subscribers.values().forEach(emitters -> emitters.remove(emitter));
        }
    }

    private void send(SseEmitter emitter, WorkflowEvent event) {
        try {
            emitter.send(SseEmitter.event()
                    .id(String.valueOf(event.sequence()))
                    .name("workflow-event")
                    .data(WorkflowQueryService.toEvent(event)));
        } catch (IOException | IllegalStateException e) {
            subscribers.values().forEach(emitters -> emitters.remove(emitter));
        }
    }
}
