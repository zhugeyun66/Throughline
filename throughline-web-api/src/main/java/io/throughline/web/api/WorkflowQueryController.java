package io.throughline.web.api;

import io.throughline.application.port.WorkflowEventStream;
import io.throughline.artifact.ArtifactType;
import io.throughline.web.api.dto.WorkflowResponses;
import io.throughline.web.api.query.WorkflowQueryService;
import io.throughline.web.api.sse.SseEventHub;
import java.util.List;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 查询与事件接口（技术方案 §14.1、§14.2）。
 */
@RestController
@RequestMapping("/api/workflows/{workflowId}")
public class WorkflowQueryController {

    private final WorkflowQueryService queries;
    private final WorkflowEventStream events;
    private final SseEventHub hub;

    public WorkflowQueryController(WorkflowQueryService queries, WorkflowEventStream events, SseEventHub hub) {
        this.queries = queries;
        this.events = events;
        this.hub = hub;
    }

    /** 工作流概览。 */
    @GetMapping
    public WorkflowResponses.WorkflowSummary summary(@PathVariable UUID workflowId) {
        return queries.summary(workflowId);
    }

    /** 指定类型产物的修订与最新内容。 */
    @GetMapping("/artifacts/{type}")
    public WorkflowResponses.Artifact artifact(@PathVariable UUID workflowId, @PathVariable ArtifactType type) {
        return queries.artifact(workflowId, type);
    }

    /** 仍未关闭的评审问题。 */
    @GetMapping("/findings")
    public List<WorkflowResponses.Finding> openFindings(@PathVariable UUID workflowId) {
        return queries.openFindings(workflowId);
    }

    /** 用户决策。 */
    @GetMapping("/decisions")
    public List<WorkflowResponses.Decision> decisions(@PathVariable UUID workflowId) {
        return queries.decisions(workflowId);
    }

    /** 按序号补取事件。 */
    @GetMapping("/events")
    public List<WorkflowResponses.Event> events(
            @PathVariable UUID workflowId,
            @RequestParam(defaultValue = "0") long afterSequence) {
        return queries.events(workflowId, afterSequence);
    }

    /** 订阅事件流；连接建立时先补取 {@code afterSequence} 之后的历史事件。 */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @PathVariable UUID workflowId,
            @RequestParam(defaultValue = "0") long afterSequence) {
        return hub.subscribe(workflowId, afterSequence, events);
    }
}
