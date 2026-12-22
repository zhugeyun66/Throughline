package io.throughline.web.api.sse;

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

    /** 订阅工作流事件；先补取 {@code afterSequence} 之后的历史事件。 */
    public SseEmitter subscribe(UUID workflowId, long afterSequence, WorkflowEventStream stream) {
        SseEmitter emitter = new SseEmitter(TIMEOUT_MILLIS);
        List<SseEmitter> emitters =
                subscribers.computeIfAbsent(workflowId, key -> new CopyOnWriteArrayList<>());
        emitters.add(emitter);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> emitters.remove(emitter));
        emitter.onError(error -> emitters.remove(emitter));
        stream.findAfter(workflowId, afterSequence).forEach(event -> send(emitter, event));
        return emitter;
    }

    @Override
    public void publish(List<WorkflowEvent> committedEvents) {
        for (WorkflowEvent event : committedEvents) {
            for (SseEmitter emitter : subscribers.getOrDefault(event.workflowId(), List.of())) {
                send(emitter, event);
            }
        }
    }

    /** 当前订阅连接数。 */
    public int subscriberCount(UUID workflowId) {
        return subscribers.getOrDefault(workflowId, List.of()).size();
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
