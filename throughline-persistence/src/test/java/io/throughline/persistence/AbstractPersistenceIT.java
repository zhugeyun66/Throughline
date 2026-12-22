package io.throughline.persistence;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 持久化集成测试基类：连接共享的嵌入式 PostgreSQL，每个测试前清空业务表。
 */
@SpringBootTest
abstract class AbstractPersistenceIT {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        EmbeddedPostgres postgres = PostgresTestSupport.instance();
        registry.add("spring.datasource.url", () -> postgres.getJdbcUrl("postgres", "postgres"));
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
    }

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE throughline.workflow_event, throughline.artifact_revision, throughline.artifact,
                               throughline.outbox_event, throughline.requirement_item, throughline.requirement_baseline,
                               throughline.review_finding, throughline.expert_consultation, throughline.decision,
                               throughline.agent_run, throughline.workflow_instance, throughline.audit_log,
                               throughline.project_brief, throughline.clarification_exchange, throughline.prd_coverage
                RESTART IDENTITY CASCADE
                """);
    }
}
