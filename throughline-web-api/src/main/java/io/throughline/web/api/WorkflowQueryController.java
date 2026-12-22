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
import org.springframework.web.bind.annotation.RequestHeader;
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

    /**
     * 指定类型产物的修订与内容。
     *
     * @param version 可选产物版本；为空时返回最新修订内容
     */
    @GetMapping("/artifacts/{type}")
    public WorkflowResponses.Artifact artifact(
            @PathVariable UUID workflowId,
            @PathVariable ArtifactType type,
            @RequestParam(required = false) String version) {
        return queries.artifact(workflowId, type, version);
    }

    /**
     * 评审问题。
     *
     * @param includeClosed 为 true 时返回全部历史评审问题（含已关闭），默认只返回仍未关闭的
     */
    @GetMapping("/findings")
    public List<WorkflowResponses.Finding> findings(
            @PathVariable UUID workflowId,
            @RequestParam(defaultValue = "false") boolean includeClosed) {
        return queries.findings(workflowId, includeClosed);
    }

    /** 澄清问答（已回答与未回答）。 */
    @GetMapping("/clarifications")
    public List<WorkflowResponses.Clarification> clarifications(@PathVariable UUID workflowId) {
        return queries.clarifications(workflowId);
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

    /**
     * 订阅事件流；连接建立时先补取 {@code afterSequence} 之后的历史事件。
     *
     * <p>浏览器 {@code EventSource} 断线重连时自动携带 {@code Last-Event-ID}；服务端取它与
     * {@code afterSequence} 的较大值作为补取起点，前端仍按事件序号去重。
     */
    @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @PathVariable UUID workflowId,
            @RequestParam(defaultValue = "0") long afterSequence,
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId) {
        return hub.subscribe(workflowId, resumeAfter(afterSequence, lastEventId), events);
    }

    private static long resumeAfter(long afterSequence, String lastEventId) {
        long base = Math.max(0, afterSequence);
        if (lastEventId == null || lastEventId.isBlank()) {
            return base;
        }
        try {
            return Math.max(base, Long.parseLong(lastEventId.trim()));
        } catch (NumberFormatException ignored) {
            return base;
        }
    }
}
