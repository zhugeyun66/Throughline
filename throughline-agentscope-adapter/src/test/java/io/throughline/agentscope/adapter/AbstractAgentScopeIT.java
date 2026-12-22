package io.throughline.agentscope.adapter;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 适配层集成测试基类：连接共享的嵌入式 PostgreSQL，每个测试前清空运行期表。
 */
@SpringBootTest
abstract class AbstractAgentScopeIT {

    @Autowired
    protected JdbcTemplate jdbcTemplate;

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        EmbeddedPostgres postgres = PostgresSupport.instance();
        String url = postgres.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
    }

    @BeforeEach
    void cleanRuntimeTables() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE agentscope_runtime.agent_context_entry, agentscope_runtime.agent_checkpoint,
                               agentscope_runtime.agent_session, agentscope_runtime.agentscope_sessions
                CASCADE
                """);
    }
}
