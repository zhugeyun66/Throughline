package io.throughline.agentcontext;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * 上下文存储集成测试基类：连接共享的嵌入式 PostgreSQL，每个测试前清空运行期表。
 */
@SpringBootTest
abstract class AbstractAgentContextIT {

    @Autowired
    protected AgentSessionService service;

    @Autowired
    protected AgentSessionRepository sessionRepository;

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
                               agentscope_runtime.agent_session
                CASCADE
                """);
    }
}
