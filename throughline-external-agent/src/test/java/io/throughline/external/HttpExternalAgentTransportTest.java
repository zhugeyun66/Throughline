package io.throughline.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.sun.net.httpserver.HttpServer;
import io.throughline.artifact.AgentRun;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * HTTP 传输：认证头只在服务端注入，状态码映射为明确失败类型（技术方案 §11.1）。
 */
class HttpExternalAgentTransportTest {

    private HttpServer server;
    private final AtomicReference<String> lastAuthorization = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private volatile int status = 200;
    private volatile String responseBody = "{\"payload\":{\"ok\":true},\"inputTokens\":10,\"outputTokens\":20}";

    @BeforeEach
    void startServer() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/agent", exchange -> {
            lastAuthorization.set(exchange.getRequestHeaders().getFirst("Authorization"));
            lastBody.set(new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private HttpExternalAgentTransport transport() {
        return new HttpExternalAgentTransport(
                URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/agent"),
                () -> "Bearer server-side-secret");
    }

    private static ExternalAgentRequest request() {
        return new ExternalAgentRequest(
                "codex", "project-1", UUID.randomUUID(), AgentRun.Role.REQUIREMENT_ANALYST, "task-1", "key-1",
                Duration.ofSeconds(10), "{\"rawRequirement\":\"x\"}", Map.of("profile", "requirement-analysis"));
    }

    @Test
    void successfulCallParsesPayloadAndKeepsSecretOutOfBody() {
        ExternalAgentResponse response = transport().call(request());

        assertThat(response.payload()).isEqualTo("{\"ok\":true}");
        assertThat(response.inputTokens()).isEqualTo(10);
        assertThat(lastAuthorization.get()).isEqualTo("Bearer server-side-secret");
        assertThat(lastBody.get()).contains("\"idempotencyKey\":\"key-1\"");
        assertThat(lastBody.get()).doesNotContain("server-side-secret");
    }

    @Test
    void statusCodesMapToFailureKinds() {
        status = 429;
        assertThatThrownBy(() -> transport().call(request())).satisfies(thrown ->
                assertThat(((ExternalAgentException) thrown).kind()).isEqualTo(ExternalAgentException.Kind.RATE_LIMITED));

        status = 401;
        assertThatThrownBy(() -> transport().call(request())).satisfies(thrown ->
                assertThat(((ExternalAgentException) thrown).kind()).isEqualTo(ExternalAgentException.Kind.AUTH));

        status = 503;
        assertThatThrownBy(() -> transport().call(request())).satisfies(thrown ->
                assertThat(((ExternalAgentException) thrown).kind()).isEqualTo(ExternalAgentException.Kind.TRANSPORT));

        status = 400;
        assertThatThrownBy(() -> transport().call(request())).satisfies(thrown ->
                assertThat(((ExternalAgentException) thrown).kind()).isEqualTo(ExternalAgentException.Kind.UNRECOVERABLE));
    }

    @Test
    void missingPayloadIsUnrecoverable() {
        responseBody = "{\"externalSessionId\":\"s-1\"}";

        assertThatThrownBy(() -> transport().call(request())).satisfies(thrown ->
                assertThat(((ExternalAgentException) thrown).kind()).isEqualTo(ExternalAgentException.Kind.UNRECOVERABLE));
    }
}
