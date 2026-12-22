package io.throughline.observability;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;

/**
 * HTTP API 限流过滤器：对 {@code /api/**} 按操作人（缺失时按来源 IP）限流，
 * 超限返回 429 与统一错误模型 {@code RATE_LIMITED}，并写入 {@code Retry-After} 头。
 *
 * <p>{@code /mcp} 由 M10 工具网关自带的滑动窗口限流独立约束，不在此重复计数。
 */
public final class ApiRateLimitFilter extends OncePerRequestFilter {

    public static final String CODE_RATE_LIMITED = "RATE_LIMITED";
    public static final String ACTOR_ID_HEADER = "X-Actor-Id";

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final SlidingWindowRequestLimiter limiter;
    private final int windowSeconds;
    private final Clock clock;
    private final MeterRegistry metrics;

    public ApiRateLimitFilter(
            SlidingWindowRequestLimiter limiter, int windowSeconds, Clock clock, MeterRegistry metrics) {
        this.limiter = Objects.requireNonNull(limiter, "limiter");
        this.windowSeconds = windowSeconds;
        this.clock = Objects.requireNonNull(clock, "clock");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String uri = request.getRequestURI();
        return uri == null || !uri.startsWith("/api/");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
            throws ServletException, IOException {
        String key = limitKey(request);
        if (!limiter.tryAcquire(key)) {
            Counter.builder("throughline.http.rate_limited")
                    .tag("scope", "api")
                    .register(metrics)
                    .increment();
            writeRateLimited(request, response);
            return;
        }
        filterChain.doFilter(request, response);
    }

    private static String limitKey(HttpServletRequest request) {
        String actorId = request.getHeader(ACTOR_ID_HEADER);
        if (actorId != null && !actorId.isBlank()) {
            return "actor:" + actorId.trim();
        }
        String remote = request.getRemoteAddr();
        return "ip:" + (remote == null || remote.isBlank() ? "unknown" : remote);
    }

    private void writeRateLimited(HttpServletRequest request, HttpServletResponse response) throws IOException {
        response.setStatus(429);
        response.setCharacterEncoding("UTF-8");
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setHeader("Retry-After", String.valueOf(windowSeconds));
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("code", CODE_RATE_LIMITED);
        body.put("message", "请求过于频繁，请稍后重试");
        body.put("path", request.getRequestURI());
        body.put("timestamp", Instant.now(clock).toString());
        response.getWriter().write(json(body));
    }

    private static String json(Map<String, Object> body) {
        try {
            return MAPPER.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            return "{\"code\":\"RATE_LIMITED\",\"message\":\"请求过于频繁\"}";
        }
    }
}
