package io.throughline.agentcontext;

import com.zaxxer.hikari.HikariDataSource;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.simple.JdbcClient;

/**
 * 上下文存储模块配置：独立数据源、独立连接池、独立迁移位置（技术方案 §9.4）。
 *
 * <p>应用通过 {@code @Import(AgentContextStoreConfiguration.class)} 启用；
 * 业务数据源与本数据源互不影响。
 */
@Configuration
@EnableConfigurationProperties(AgentContextProperties.class)
@ComponentScan(basePackages = "io.throughline.agentcontext")
public class AgentContextStoreConfiguration {

    @Bean(name = "agentContextDataSource", destroyMethod = "close")
    public HikariDataSource agentContextDataSource(AgentContextProperties properties) {
        HikariDataSource dataSource = new HikariDataSource();
        dataSource.setPoolName("agent-context-pool");
        dataSource.setJdbcUrl(properties.url());
        dataSource.setUsername(properties.username());
        dataSource.setPassword(properties.password());
        dataSource.setMaximumPoolSize(properties.maxPoolSize());
        return dataSource;
    }

    @Bean("agentContextJdbcClient")
    public JdbcClient agentContextJdbcClient(@Qualifier("agentContextDataSource") DataSource dataSource) {
        return JdbcClient.create(dataSource);
    }

    @Bean
    public AgentContextSchemaInitializer agentContextSchemaInitializer(
            @Qualifier("agentContextDataSource") DataSource dataSource) {
        return new AgentContextSchemaInitializer(dataSource);
    }
}
