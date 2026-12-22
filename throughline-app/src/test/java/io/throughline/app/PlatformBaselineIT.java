package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * M0 集成测试：验证应用可在 embedded-postgres 上启动，Flyway 基线迁移生效，健康检查可用。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class PlatformBaselineIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();

    @LocalServerPort
    private int port;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }

    @DynamicPropertySource
    static void registerDatasource(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @Test
    void flywayBaselineMigrationIsApplied() {
        // 历史表中还会有一条 "<< Flyway Schema Creation >>" 记录（create-schemas 产生），这里只断言基线迁移本身。
        Integer baselineCount = jdbcTemplate.queryForObject(
                "select count(*) from throughline.flyway_schema_history where version = '1' and success = true",
                Integer.class);
        assertThat(baselineCount).isEqualTo(1);

        String milestone = jdbcTemplate.queryForObject(
                "select bootstrap_val from throughline.platform_bootstrap where bootstrap_key = 'milestone'", String.class);
        assertThat(milestone).isEqualTo("M0");
    }

    @Test
    void healthEndpointIsUpAndEchoesTraceId() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/actuator/health"))
                .header("X-Trace-Id", "trace-baseline-0001")
                .GET()
                .build();
        HttpResponse<String> response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body()).contains("\"status\":\"UP\"");
        assertThat(response.headers().firstValue("X-Trace-Id").orElse("")).isEqualTo("trace-baseline-0001");
    }

    @Test
    void prometheusEndpointExposesBusinessAndContextGauges() throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/actuator/prometheus"))
                .GET()
                .build();
        HttpResponse<String> response =
                HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(response.body())
                .contains("throughline_workflows{")
                .contains("throughline_agent_runs{")
                .contains("throughline_review_findings{")
                .contains("throughline_context_sessions{")
                .contains("throughline_sse_subscribers");
    }
}