package io.throughline.persistence;

import java.time.Clock;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

/**
 * 持久化模块配置：实体、JPA 仓库与本模块的 Bean。
 *
 * <p>应用通过 {@code @Import(PersistenceConfiguration.class)} 启用；业务数据源沿用 Spring Boot 的
 * {@code spring.datasource} 自动配置。{@code agentscope_runtime} schema 的独立数据源与连接池在 M6 落实。
 */
@Configuration
@EntityScan(basePackages = "io.throughline.persistence")
@EnableJpaRepositories(basePackages = "io.throughline.persistence")
@ComponentScan(basePackages = "io.throughline.persistence")
public class PersistenceConfiguration {

    @Bean
    public Clock systemClock() {
        return Clock.systemUTC();
    }
}
