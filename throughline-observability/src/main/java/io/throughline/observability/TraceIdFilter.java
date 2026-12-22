package io.throughline.observability;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * 请求链路与 HTTP 指标过滤器：写入 {@code X-Trace-Id} 与 MDC，并记录低基数请求量/耗时指标。
 */
public final class TraceIdFilter extends OncePerRequestFilter {

    private final MeterRegistry metrics;

    public TraceIdFilter(MeterRegistry metrics) {
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String traceId = TraceContext.resolveTraceId(request.getHeader(TraceContext.TRACE_ID_HEADER));
        String workflowId = TraceContext.workflowIdFromPath(request.getRequestURI());
        TraceContext.put(traceId, workflowId, null);
        response.setHeader(TraceContext.TRACE_ID_HEADER, traceId);
        long started = System.nanoTime();
        boolean failed = false;
        try {
            filterChain.doFilter(request, response);
        } catch (IOException | ServletException | RuntimeException e) {
            failed = true;
            throw e;
        } finally {
            String method = request.getMethod() == null ? "UNKNOWN" : request.getMethod();
            String path = normalizePath(request.getRequestURI());
            String statusClass = failed
                    ? "5xx"
                    : response.getStatus() / 100 + "xx";
            Counter.builder("throughline.http.requests")
                    .tags("method", method, "path", path, "status", statusClass)
                    .register(metrics)
                    .increment();
            Timer.builder("throughline.http.latency")
                    .tags("method", method, "path", path)
                    .register(metrics)
                    .record(Duration.ofNanos(Math.max(0, System.nanoTime() - started)));
            TraceContext.clear();
        }
    }

    /** 归一化路径：UUID 与数字路径段替换为占位符，避免指标标签基数爆炸。 */
    static String normalizePath(String uri) {
        if (uri == null || uri.isBlank()) {
            return "/";
        }
        int queryStart = uri.indexOf('?');
        String path = queryStart >= 0 ? uri.substring(0, queryStart) : uri;
        int fragmentStart = path.indexOf('#');
        if (fragmentStart >= 0) {
            path = path.substring(0, fragmentStart);
        }
        String normalized = path.replaceAll(
                "/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}", "/{id}");
        return normalized.replaceAll("/\\d+", "/{n}");
    }
}
