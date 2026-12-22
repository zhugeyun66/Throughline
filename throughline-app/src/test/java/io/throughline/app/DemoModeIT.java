package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 本地演示模式 + Outbox 定时消费验收：无需外部连接器，Fake Agent 自动驱动澄清→冻结→评审→验收→导出，
 * 并且没有待补事件时 SSE 也会立即冲刷响应头（客户端不会永远停在“连接事件流中”）。
 */
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "throughline.demo.enabled=true",
            "throughline.worker.enabled=true",
            "throughline.worker.initial-delay=PT0.2S",
            "throughline.worker.poll-interval=PT0.2S"
        })
class DemoModeIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final String PROJECT_ID = "project-1";
    private static final String OWNER_ID = "owner-1";
    private static final String MEMBER_ID = "member-1";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
        registry.add("throughline.security.members[0].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[0].actor", () -> OWNER_ID);
        registry.add("throughline.security.members[0].role", () -> "PRODUCT_DECISION_MAKER");
        registry.add("throughline.security.members[1].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[1].actor", () -> MEMBER_ID);
        registry.add("throughline.security.members[1].role", () -> "PROJECT_MEMBER");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @Test
    void fakeDemoAgentsAndScheduledOutboxWorkerDriveFullClosedLoop() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"TPL-v1.0","rawRequirement":"本地演示需求","idempotencyKey":"demo-start-1"}
                """,
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(created.statusCode()).isEqualTo(201);
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());

        waitForState(workflowId, "WAITING_USER_CLARIFICATION");
        JsonNode clarifications = json(get("/api/workflows/" + workflowId + "/clarifications"));
        assertThat(clarifications).hasSize(1);
        String exchangeId = clarifications.get(0).get("exchangeId").asText();

        assertThat(post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"demo-answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER").statusCode()).isEqualTo(200);
        waitForState(workflowId, "WAITING_BASELINE_CONFIRM");
        assertThat(post(
                "/api/workflows/" + workflowId + "/baseline/confirmations",
                """
                {"idempotencyKey":"demo-confirm-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER").statusCode()).isEqualTo(200);
        waitForState(workflowId, "ACCEPTANCE_READY");

        HttpResponse<String> exported = post(
                "/api/workflows/" + workflowId + "/export",
                """
                {"idempotencyKey":"demo-export-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(exported.statusCode()).isEqualTo(200);
        assertThat(state(workflowId)).isEqualTo("EXPORTED");

        HttpResponse<String> prd = get("/api/workflows/" + workflowId + "/export/prd");
        assertThat(prd.statusCode()).isEqualTo(200);
        assertThat(prd.body()).contains("# 示例产品 PRD", "> **导出信息**", "> - PRD 版本：PRD-v1.1");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.outbox_event WHERE status <> 'PROCESSED'", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.agent_run WHERE status = 'SUCCEEDED'", Integer.class))
                .isGreaterThan(0);
    }

    @Test
    void sseStreamFlushesWhenThereAreNoBackloggedEvents() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"TPL-v1.0","rawRequirement":"SSE 心跳需求","idempotencyKey":"demo-sse-1"}
                """,
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());
        long latest = json(get("/api/workflows/" + workflowId)).get("lastEventSequence").asLong();

        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/workflows/" + workflowId
                        + "/stream?afterSequence=" + latest))
                .GET()
                .build();
        HttpResponse<java.io.InputStream> stream =
                client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        try (java.io.BufferedReader reader = new java.io.BufferedReader(
                new java.io.InputStreamReader(stream.body(), java.nio.charset.StandardCharsets.UTF_8))) {
            assertThat(stream.statusCode()).isEqualTo(200);
            String firstLine = reader.readLine();
            assertThat(firstLine).startsWith(":");
        }
    }

    private void waitForState(UUID workflowId, String expected) throws Exception {
        await(() -> state(workflowId).equals(expected), "等待状态 " + expected + " 超时，当前=" + state(workflowId));
    }

    private void await(ThrowingBooleanSupplier condition, String message) throws Exception {
        Instant deadline = Instant.now().plusSeconds(20);
        while (Instant.now().isBefore(deadline)) {
            try {
                if (condition.getAsBoolean()) {
                    return;
                }
            } catch (Exception ignored) {
                // 继续轮询
            }
            Thread.sleep(150);
        }
        throw new AssertionError(message + "（当前状态=" + stateOfLast() + "）");
    }

    private UUID lastWorkflowId;

    private String stateOfLast() {
        try {
            return lastWorkflowId == null ? "unknown" : state(lastWorkflowId);
        } catch (Exception e) {
            return "unknown";
        }
    }

    @FunctionalInterface
    private interface ThrowingBooleanSupplier {
        boolean getAsBoolean() throws Exception;
    }

    private String state(UUID workflowId) throws Exception {
        lastWorkflowId = workflowId;
        return json(get("/api/workflows/" + workflowId)).get("state").asText();
    }

    private long version(UUID workflowId) throws Exception {
        return json(get("/api/workflows/" + workflowId)).get("version").asLong();
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> post(String path, String body, String actorId, String role) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .header("X-Actor-Id", actorId)
                .header("X-Actor-Role", role)
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) throws Exception {
        return MAPPER.readTree(response.body());
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }
}
