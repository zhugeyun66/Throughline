package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

class FlywayMigrationIT extends AbstractPersistenceIT {

    @Test
    void businessTablesAreCreated() {
        List<String> tables = jdbcTemplate.queryForList("""
                        SELECT table_name FROM information_schema.tables
                        WHERE table_schema = 'throughline' AND table_name <> 'flyway_schema_history'
                        ORDER BY table_name
                        """, String.class);

        assertThat(tables).containsExactlyInAnyOrder(
                "agent_run",
                "artifact",
                "artifact_revision",
                "audit_log",
                "clarification_exchange",
                "decision",
                "expert_consultation",
                "knowledge_chunk",
                "knowledge_document",
                "outbox_event",
                "prd_coverage",
                "project_brief",
                "requirement_baseline",
                "requirement_item",
                "review_finding",
                "tool_call_audit",
                "workflow_event",
                "workflow_instance");
    }

    @Test
    void runtimeSchemaIsCreatedForAgentScopeContext() {
        Integer schemas = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM information_schema.schemata WHERE schema_name = 'agentscope_runtime'",
                Integer.class);

        assertThat(schemas).isEqualTo(1);
    }

    @Test
    void migrationIsRecordedAsSuccessful() {
        Integer applied = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.flyway_schema_history WHERE version IN ('2', '3', '4', '5', '6') AND success = true",
                Integer.class);

        assertThat(applied).isEqualTo(5);
    }
}
