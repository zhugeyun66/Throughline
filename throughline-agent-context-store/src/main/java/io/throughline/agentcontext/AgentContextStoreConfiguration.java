package io.throughline.agentcontext;

import com.zaxxer.hikari.HikariDataSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 上下文存储模块配置：独立数据源、独立连接池、独立迁移位置（技术方案 §9.4）。
 *
 * <p>应用通过 {@code @Import(AgentContextStoreConfiguration.class)} 启用；
 * 运行期数据源由 {@link AgentContextDataSource} 持有，不与业务数据源争抢自动配置。
 */
@Configuration
@EnableScheduling
@EnableConfigurationProperties({AgentContextProperties.class, AgentContextRetentionProperties.class})
@ComponentScan(basePackages = "io.throughline.agentcontext")
public class AgentContextStoreConfiguration {

    @Bean
    public AgentContextDataSource agentContextDataSource(AgentContextProperties properties) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("agent-context-pool");
        dataSource.setJdbcUrl(properties.url());
        dataSource.setUsername(properties.username());
        dataSource.setPassword(properties.password());
        dataSource.setMaximumPoolSize(properties.maxPoolSize());
        return new AgentContextDataSource(dataSource);
    }

    @Bean
    public AgentContextJdbcClient agentContextJdbcClient(AgentContextDataSource holder) {
        return new AgentContextJdbcClient(JdbcClient.create(holder.dataSource()));
    }

    @Bean
    public AgentContextSchemaInitializer agentContextSchemaInitializer(AgentContextDataSource holder) {
        return new AgentContextSchemaInitializer(holder.dataSource());
    }
}
