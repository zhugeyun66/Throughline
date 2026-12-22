package io.throughline.agentcontext;

import java.util.Objects;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 运行期上下文 {@link JdbcClient} 的持有者。
 *
 * <p>与 {@link AgentContextDataSource} 同理：不把 {@code JdbcClient} 暴露成 Spring Bean，
 * 否则会让业务侧的 {@code JdbcClient} 自动配置退场，持久化仓库会误用运行期数据源。
 */
public final class AgentContextJdbcClient {

    private final JdbcClient client;

    public AgentContextJdbcClient(JdbcClient client) {
        this.client = Objects.requireNonNull(client, "client");
    }

    /** 运行期上下文的 JDBC 客户端。 */
    public JdbcClient client() {
        return client;
    }
}
