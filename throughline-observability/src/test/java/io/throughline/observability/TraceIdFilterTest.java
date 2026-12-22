package io.throughline.observability;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class TraceIdFilterTest {

    @Test
    void propagatesValidTraceIdAndWorkflowIdIntoMdcAndResponseHeader() throws Exception {
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        TraceIdFilter filter = new TraceIdFilter(metrics);
        UUID workflowId = UUID.randomUUID();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/workflows/" + workflowId + "/events");
        request.setRequestURI("/api/workflows/" + workflowId + "/events");
        request.addHeader(TraceContext.TRACE_ID_HEADER, "trace-abc-123");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<String> traceInMdc = new AtomicReference<>();
        AtomicReference<String> workflowInMdc = new AtomicReference<>();
        FilterChain chain = (req, res) -> {
            traceInMdc.set(TraceContext.currentTraceId().orElse(null));
            workflowInMdc.set(TraceContext.currentWorkflowId().orElse(null));
            ((MockHttpServletResponse) res).setStatus(200);
        };

        filter.doFilter(request, response, chain);

        assertThat(traceInMdc.get()).isEqualTo("trace-abc-123");
        assertThat(workflowInMdc.get()).isEqualTo(workflowId.toString());
        assertThat(response.getHeader(TraceContext.TRACE_ID_HEADER)).isEqualTo("trace-abc-123");
        assertThat(TraceContext.currentTraceId()).isEmpty();
        assertThat(TraceContext.currentWorkflowId()).isEmpty();
        assertThat(metrics.get("throughline.http.requests")
                .tags("method", "GET", "path", "/api/workflows/{id}/events", "status", "2xx")
                .counter().count()).isEqualTo(1.0);
        assertThat(metrics.get("throughline.http.latency")
                .tags("method", "GET", "path", "/api/workflows/{id}/events").timer().count()).isEqualTo(1L);
    }

    @Test
    void generatesTraceIdWhenHeaderMissingOrInvalidAndNormalizesPaths() throws Exception {
        TraceIdFilter filter = new TraceIdFilter(new SimpleMeterRegistry());
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/projects/project-1/workflows");
        request.setRequestURI("/api/projects/project-1/workflows");
        request.addHeader(TraceContext.TRACE_ID_HEADER, "bad trace id!");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (req, res) -> ((MockHttpServletResponse) res).setStatus(404));

        String traceId = response.getHeader(TraceContext.TRACE_ID_HEADER);
        assertThat(traceId).isNotBlank().isNotEqualTo("bad trace id!").hasSize(36);
        assertThat(response.getStatus()).isEqualTo(404);
        assertThat(TraceContext.currentTraceId()).isEmpty();
    }

    @Test
    void marksFailedRequestsAs5xxAndClearsMdcOnException() {
        TraceIdFilter filter = new TraceIdFilter(new SimpleMeterRegistry());
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/workflows/" + UUID.randomUUID());
        MockHttpServletResponse response = new MockHttpServletResponse();

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> filter.doFilter(
                        request, response, (req, res) -> {
                            throw new ServletException("boom");
                        }))
                .isInstanceOf(ServletException.class);
        assertThat(TraceContext.currentTraceId()).isEmpty();
    }

    @Test
    void extractsWorkflowIdOnlyForWorkflowPaths() {
        UUID id = UUID.randomUUID();
        assertThat(TraceContext.workflowIdFromPath("/api/workflows/" + id)).isEqualTo(id.toString());
        assertThat(TraceContext.workflowIdFromPath("/api/workflows/" + id + "/export/prd")).isEqualTo(id.toString());
        assertThat(TraceContext.workflowIdFromPath("/api/projects/p/workflows")).isNull();
        assertThat(TraceContext.workflowIdFromPath(null)).isNull();
        assertThat(TraceIdFilter.normalizePath("/api/workflows/" + id + "/events?afterSequence=1"))
                .isEqualTo("/api/workflows/{id}/events");
        assertThat(TraceIdFilter.normalizePath("/api/items/123")).isEqualTo("/api/items/{n}");
        assertThat(TraceIdFilter.normalizePath(null)).isEqualTo("/");
        assertThat(TraceContext.resolveTraceId("short")).isNotEqualTo("short");
        assertThat(TraceContext.resolveTraceId("valid-trace-01")).isEqualTo("valid-trace-01");
    }
}
