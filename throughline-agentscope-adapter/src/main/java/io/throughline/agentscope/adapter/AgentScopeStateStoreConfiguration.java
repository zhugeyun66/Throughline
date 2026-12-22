package io.throughline.agentscope.adapter;

import io.agentscope.core.state.AgentStateStore;
import io.agentscope.extensions.postgresql.state.PostgresAgentStateStore;
import io.throughline.agentcontext.AgentContextSchemaInitializer;
import io.throughline.agentcontext.AgentContextStoreConfiguration;
import io.throughline.agentcontext.AgentSessionService;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;

/**
 * AgentScope 状态存储装配：官方 PostgreSQL 实现 + 项目作用域隔离。
 *
 * <p>状态表落在运行期 schema {@code agentscope_runtime}，与业务表物理隔离；
 * 平台自管的会话元数据与检查点由 {@code agent-context-store} 负责。
 */
@Configuration
@Import(AgentContextStoreConfiguration.class)
public class AgentScopeStateStoreConfiguration {

    /** AgentScope 状态表名。 */
    public static final String STATE_TABLE = "agentscope_sessions";

    @Bean
    public AgentStateStore agentStateStore(
            @Qualifier("agentContextDataSource") DataSource dataSource, AgentSessionService sessions) {
        AgentStateStore delegate = new PostgresAgentStateStore(
                dataSource, AgentContextSchemaInitializer.SCHEMA, STATE_TABLE, true);
        return new ProjectScopedAgentStateStore(delegate, sessions);
    }
}
