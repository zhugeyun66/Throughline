package io.throughline.app;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import io.throughline.agentcontext.AgentContextJdbcClient;
import io.throughline.agentcontext.SessionStatus;
import io.throughline.artifact.AgentRun;
import io.throughline.workflow.WorkflowState;
import java.util.function.Supplier;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 关键业务指标绑定（技术方案 §16）：工作流状态、Agent 运行结果、评审问题、待决策、知识审批与上下文会话。
 *
 * <p>每次抓取时以低基数 Gauge 查询数据库；查询失败时回退为 0，避免影响 Prometheus 抓取。
 */
@Configuration
public class ProductionMetricsConfiguration {

    @Bean
    public MeterBinder throughlineBusinessMetrics(
            JdbcTemplate jdbcTemplate, ObjectProvider<AgentContextJdbcClient> contextClientProvider) {
        return registry -> {
            for (WorkflowState state : WorkflowState.values()) {
                gauge(registry, "throughline.workflows", "state", state.name(),
                        () -> count(jdbcTemplate,
                                "SELECT count(*) FROM throughline.workflow_instance WHERE state = ?", state.name()));
            }
            for (AgentRun.Status status : AgentRun.Status.values()) {
                gauge(registry, "throughline.agent_runs", "status", status.name(),
                        () -> count(jdbcTemplate,
                                "SELECT count(*) FROM throughline.agent_run WHERE status = ?", status.name()));
            }
            gauge(registry, "throughline.review_findings", "scope", "open_blocker",
                    () -> count(jdbcTemplate, """
                            SELECT count(*) FROM throughline.review_finding
                            WHERE status NOT IN ('RESOLVED', 'WITHDRAWN') AND severity = 'BLOCKER'
                            """));
            gauge(registry, "throughline.review_findings", "scope", "open_major",
                    () -> count(jdbcTemplate, """
                            SELECT count(*) FROM throughline.review_finding
                            WHERE status NOT IN ('RESOLVED', 'WITHDRAWN') AND severity = 'MAJOR'
                            """));
            gauge(registry, "throughline.review_findings", "scope", "open_total",
                    () -> count(jdbcTemplate, """
                            SELECT count(*) FROM throughline.review_finding
                            WHERE status NOT IN ('RESOLVED', 'WITHDRAWN')
                            """));
            gauge(registry, "throughline.decisions", "status", "PENDING",
                    () -> count(jdbcTemplate, "SELECT count(*) FROM throughline.decision WHERE status = ?", "PENDING"));
            gauge(registry, "throughline.knowledge_documents", "status", "APPROVED",
                    () -> count(jdbcTemplate,
                            "SELECT count(*) FROM throughline.knowledge_document WHERE approval_status = ?", "APPROVED"));

            AgentContextJdbcClient contextClient = contextClientProvider.getIfAvailable();
            if (contextClient != null) {
                JdbcClient client = contextClient.client();
                for (SessionStatus status : SessionStatus.values()) {
                    gauge(registry, "throughline.context_sessions", "status", status.name(),
                            () -> count(client,
                                    "SELECT count(*) FROM agentscope_runtime.agent_session WHERE status = ?",
                                    status.name()));
                }
                gauge(registry, "throughline.context_archived_entries", "type", "redacted",
                        () -> count(client, """
                                SELECT count(*) FROM agentscope_runtime.agent_context_entry
                                WHERE payload = '{"archived":true}'
                                """));
            }
        };
    }

    private static void gauge(
            MeterRegistry registry, String name, String tagKey, String tagValue, Supplier<Number> supplier) {
        Gauge.builder(name, supplier, value -> {
            Number result = value.get();
            return result == null ? 0.0 : result.doubleValue();
        }).tags(tagKey, tagValue).register(registry);
    }

    private static Long count(JdbcTemplate jdbcTemplate, String sql, Object... args) {
        try {
            Long value = jdbcTemplate.queryForObject(sql, Long.class, args);
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            return 0L;
        }
    }

    private static Long count(JdbcClient client, String sql, Object... args) {
        try {
            Long value = args.length == 0
                    ? client.sql(sql).query(Long.class).single()
                    : client.sql(sql).param(args[0]).query(Long.class).single();
            return value == null ? 0L : value;
        } catch (RuntimeException e) {
            return 0L;
        }
    }
}
