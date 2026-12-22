package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.throughline.application.security.AuditEntry;
import io.throughline.external.ExternalAgentRequest;
import io.throughline.external.HandoffPackage;
import io.throughline.external.HandoffService;
import io.throughline.external.ImportedHandoff;
import io.throughline.persistence.audit.AuditLogRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * M9 交接包导入 HTTP 端点验收：保留输入摘要、操作人与时间并写审计；权限、载荷与不存在场景返回统一错误。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class HandoffImportApiIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Path HANDOFF_ROOT = createHandoffRoot();
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String OWNER_ID = "owner-1";
    private static final String MEMBER_ID = "member-1";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private HandoffService handoffService;

    @Autowired
    private AuditLogRepository auditLogRepository;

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
        registry.add("throughline.workbuddy.enabled", () -> "true");
        registry.add("throughline.workbuddy.transport", () -> "manual");
        registry.add("throughline.workbuddy.handoff-root", HANDOFF_ROOT::toString);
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

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("TRUNCATE TABLE throughline.audit_log");
    }

    @Test
    void importStoresPayloadDigestOperatorAndAudit() throws Exception {
        HandoffPackage handoff = handoffService.export(request("handoff-key-1"), "请人工完成后导入", NOW);
        String payload = "{\"mode\":\"STRUCTURED\",\"sections\":{\"scope\":\"本期范围\"}}";

        HttpResponse<String> response = importPayload(handoff.packageId(), payload, MEMBER_ID, "PROJECT_MEMBER");

        assertThat(response.statusCode()).isEqualTo(201);
        JsonNode body = json(response);
        assertThat(body.get("packageId").asText()).isEqualTo(handoff.packageId());
        assertThat(body.get("idempotencyKey").asText()).isEqualTo("handoff-key-1");
        assertThat(body.get("inputDigest").asText()).isEqualTo(handoff.inputDigest());
        assertThat(body.get("operator").asText()).isEqualTo(MEMBER_ID);
        assertThat(body.get("importedAt").isNull()).isFalse();

        ImportedHandoff imported = handoffService.findImported("handoff-key-1").orElseThrow();
        assertThat(imported.payload()).isEqualTo(payload);
        assertThat(imported.inputDigest()).isEqualTo(handoff.inputDigest());
        assertThat(imported.operator()).isEqualTo(MEMBER_ID);

        assertThat(auditLogRepository.findByProject(PROJECT_ID)).singleElement().satisfies(entry -> {
            assertThat(entry.action()).isEqualTo("HANDOFF_IMPORT");
            assertThat(entry.actorId()).isEqualTo(MEMBER_ID);
            assertThat(entry.workflowId()).isEqualTo(handoff.workflowId());
            assertThat(entry.resourceVersion()).isEqualTo(handoff.inputDigest());
            assertThat(entry.idempotencyKey()).isEqualTo("handoff-key-1");
        });

        HttpResponse<String> replay = importPayload(
                handoff.packageId(), "{\"mode\":\"IMPORT\"}", MEMBER_ID, "PROJECT_MEMBER");
        assertThat(replay.statusCode()).isEqualTo(201);
        assertThat(auditLogRepository.findByProject(PROJECT_ID))
                .extracting(AuditEntry::action)
                .containsExactly("HANDOFF_IMPORT");
    }

    @Test
    void importRejectsMissingIdentityWrongProjectInvalidPayloadAndUnknownPackage() throws Exception {
        HandoffPackage handoff = handoffService.export(request("handoff-key-2"), "说明", NOW);
        String validPayload = "{\"mode\":\"STRUCTURED\"}";

        HttpResponse<String> anonymous = sendImport(handoff.packageId(), validPayload, null, null);
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).get("code").asText()).isEqualTo("UNAUTHORIZED");

        HttpResponse<String> outsider = sendImport(handoff.packageId(), validPayload, "outsider-1", "PROJECT_MEMBER");
        assertThat(outsider.statusCode()).isEqualTo(403);
        assertThat(json(outsider).get("code").asText()).isEqualTo("PERMISSION_DENIED");

        for (String badPayload : new String[] {"{not json", "[1,2]", "  ", "null"}) {
            HttpResponse<String> invalid = sendImport(handoff.packageId(), badPayload, MEMBER_ID, "PROJECT_MEMBER");
            assertThat(invalid.statusCode()).as(badPayload).isEqualTo(400);
            assertThat(json(invalid).get("code").asText()).isEqualTo("INVALID_REQUEST");
        }

        HttpResponse<String> missingField = post(
                "/api/handoffs/" + handoff.packageId() + "/import", "{}", MEMBER_ID, "PROJECT_MEMBER");
        assertThat(missingField.statusCode()).isEqualTo(400);

        HttpResponse<String> unknown = sendImport("handoff-missing", validPayload, OWNER_ID, "PRODUCT_DECISION_MAKER");
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(json(unknown).get("code").asText()).isEqualTo("NOT_FOUND");

        assertThat(auditLogRepository.findByProject(PROJECT_ID)).isEmpty();
        assertThat(handoffService.findImported("handoff-key-2")).isEmpty();
    }

    private static ExternalAgentRequest request(String idempotencyKey) {
        return new ExternalAgentRequest(
                "workbuddy",
                PROJECT_ID,
                UUID.randomUUID(),
                io.throughline.artifact.AgentRun.Role.PRD_AUTHOR,
                "task-1",
                idempotencyKey,
                Duration.ofMinutes(1),
                "{\"baseline\":\"REQ-v1.0\"}",
                Map.of("profile", "prd-author"));
    }

    private HttpResponse<String> importPayload(String packageId, String payload, String actorId, String role)
            throws Exception {
        return sendImport(packageId, payload, actorId, role);
    }

    private HttpResponse<String> sendImport(String packageId, String payload, String actorId, String role)
            throws Exception {
        String body = MAPPER.writeValueAsString(Map.of("payload", payload));
        return post("/api/handoffs/" + packageId + "/import", body, actorId, role);
    }

    private HttpResponse<String> post(String path, String body, String actorId, String role) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (actorId != null) {
            builder.header("X-Actor-Id", actorId).header("X-Actor-Role", role);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) throws IOException {
        return MAPPER.readTree(response.body());
    }

    private static Path createHandoffRoot() {
        try {
            return Files.createTempDirectory("throughline-handoff-it-");
        } catch (IOException e) {
            throw new UncheckedIOException("无法创建临时交接目录", e);
        }
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }
}
