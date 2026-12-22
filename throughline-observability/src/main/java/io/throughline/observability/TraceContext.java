package io.throughline.observability;

import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.slf4j.MDC;

/**
 * 链路追踪上下文：统一 MDC 键 {@code traceId}、{@code workflowId}、{@code agentRunId}（技术方案 §16）。
 */
public final class TraceContext {

    public static final String TRACE_ID_HEADER = "X-Trace-Id";
    public static final String TRACE_ID = "traceId";
    public static final String WORKFLOW_ID = "workflowId";
    public static final String AGENT_RUN_ID = "agentRunId";

    private static final Pattern SAFE_TRACE_ID = Pattern.compile("[A-Za-z0-9._-]{8,64}");
    private static final Pattern WORKFLOW_PATH =
            Pattern.compile("/api/workflows/([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})(?:/.*)?");

    private TraceContext() {
    }

    /** 校验并返回外部传入的 traceId；缺失或非法时生成新值。 */
    public static String resolveTraceId(String headerValue) {
        if (headerValue != null && SAFE_TRACE_ID.matcher(headerValue.trim()).matches()) {
            return headerValue.trim();
        }
        return UUID.randomUUID().toString();
    }

    /** 从请求路径提取工作流标识（用于 MDC 关联）。 */
    public static String workflowIdFromPath(String uri) {
        if (uri == null) {
            return null;
        }
        Matcher matcher = WORKFLOW_PATH.matcher(uri);
        return matcher.matches() ? matcher.group(1) : null;
    }

    /** 当前线程的 traceId。 */
    public static Optional<String> currentTraceId() {
        return Optional.ofNullable(MDC.get(TRACE_ID));
    }

    /** 当前线程的 workflowId。 */
    public static Optional<String> currentWorkflowId() {
        return Optional.ofNullable(MDC.get(WORKFLOW_ID));
    }

    /** 当前线程的 agentRunId（运行期由 Worker 写入）。 */
    public static Optional<String> currentAgentRunId() {
        return Optional.ofNullable(MDC.get(AGENT_RUN_ID));
    }

    /** 设置链路 MDC 字段；空值将被忽略。 */
    public static void put(String traceId, String workflowId, String agentRunId) {
        if (traceId != null && !traceId.isBlank()) {
            MDC.put(TRACE_ID, traceId);
        }
        if (workflowId != null && !workflowId.isBlank()) {
            MDC.put(WORKFLOW_ID, workflowId);
        }
        if (agentRunId != null && !agentRunId.isBlank()) {
            MDC.put(AGENT_RUN_ID, agentRunId);
        }
    }

    /** 清理当前线程的全部链路 MDC 字段。 */
    public static void clear() {
        MDC.remove(TRACE_ID);
        MDC.remove(WORKFLOW_ID);
        MDC.remove(AGENT_RUN_ID);
    }
}
