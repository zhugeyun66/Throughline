package io.throughline.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class ApiRateLimitFilterTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");

    private static ApiRateLimitFilter filter(int limit, int windowSeconds, SimpleMeterRegistry metrics) {
        return new ApiRateLimitFilter(
                new SlidingWindowRequestLimiter(limit, Duration.ofSeconds(windowSeconds),
                        Clock.fixed(NOW, ZoneOffset.UTC)),
                windowSeconds, Clock.fixed(NOW, ZoneOffset.UTC), metrics);
    }

    @Test
    void rateLimitsPerActorAndReturnsUnifiedErrorBody() throws Exception {
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        ApiRateLimitFilter filter = filter(2, 60, metrics);
        AtomicInteger passed = new AtomicInteger();

        MockHttpServletResponse first = invoke(filter, request("/api/workflows", "member-1"), passed);
        MockHttpServletResponse second = invoke(filter, request("/api/workflows", "member-1"), passed);
        MockHttpServletResponse third = invoke(filter, request("/api/workflows", "member-1"), passed);

        assertThat(first.getStatus()).isEqualTo(200);
        assertThat(second.getStatus()).isEqualTo(200);
        assertThat(third.getStatus()).isEqualTo(429);
        assertThat(passed.get()).isEqualTo(2);
        assertThat(third.getHeader("Retry-After")).isEqualTo("60");
        assertThat(third.getContentType()).startsWith("application/json");
        JsonNode body = MAPPER.readTree(third.getContentAsString());
        assertThat(body.get("code").asText()).isEqualTo("RATE_LIMITED");
        assertThat(body.get("message").asText()).contains("请求过于频繁");
        assertThat(body.get("path").asText()).isEqualTo("/api/workflows");
        assertThat(body.get("timestamp").asText()).isEqualTo(NOW.toString());
        assertThat(metrics.get("throughline.http.rate_limited").tag("scope", "api").counter().count())
                .isEqualTo(1.0);

        // 其他操作人独立计数
        MockHttpServletResponse other = invoke(filter, request("/api/workflows", "owner-1"), passed);
        assertThat(other.getStatus()).isEqualTo(200);
        assertThat(passed.get()).isEqualTo(3);
    }

    @Test
    void fallsBackToRemoteAddressAndSkipsNonApiOrMcpPaths() throws Exception {
        SimpleMeterRegistry metrics = new SimpleMeterRegistry();
        ApiRateLimitFilter filter = filter(1, 60, metrics);
        AtomicInteger passed = new AtomicInteger();

        MockHttpServletRequest anonymous = new MockHttpServletRequest("GET", "/api/workflows/x");
        anonymous.setRequestURI("/api/workflows/x");
        anonymous.setRemoteAddr("10.0.0.5");
        assertThat(invoke(filter, anonymous, passed).getStatus()).isEqualTo(200);
        assertThat(invoke(filter, anonymous, passed).getStatus()).isEqualTo(429);

        MockHttpServletRequest health = new MockHttpServletRequest("GET", "/actuator/health");
        health.setRequestURI("/actuator/health");
        assertThat(filter.shouldNotFilter(health)).isTrue();
        MockHttpServletRequest mcp = new MockHttpServletRequest("POST", "/mcp");
        mcp.setRequestURI("/mcp");
        assertThat(filter.shouldNotFilter(mcp)).isTrue();
    }

    @Test
    void slidingWindowExpiresOldRequests() {
        MutableClock clock = new MutableClock(NOW);
        SlidingWindowRequestLimiter limiter = new SlidingWindowRequestLimiter(2, Duration.ofSeconds(60), clock);
        assertThat(limiter.tryAcquire("actor:a")).isTrue();
        assertThat(limiter.tryAcquire("actor:a")).isTrue();
        assertThat(limiter.tryAcquire("actor:a")).isFalse();
        clock.advance(Duration.ofSeconds(61));
        assertThat(limiter.tryAcquire("actor:a")).isTrue();

        assertThatThrownBy(() -> new SlidingWindowRequestLimiter(0, Duration.ofSeconds(1), clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowRequestLimiter(1, Duration.ZERO, clock))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowRequestLimiter(1, Duration.ofSeconds(1), null))
                .isInstanceOf(NullPointerException.class);
    }

    private static MockHttpServletRequest request(String uri, String actorId) {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", uri);
        request.setRequestURI(uri);
        request.addHeader(ApiRateLimitFilter.ACTOR_ID_HEADER, actorId);
        return request;
    }

    private static MockHttpServletResponse invoke(
            ApiRateLimitFilter filter, MockHttpServletRequest request, AtomicInteger passed) throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        filter.doFilter(request, response, (req, res) -> {
            passed.incrementAndGet();
            ((MockHttpServletResponse) res).setStatus(200);
        });
        return response;
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
