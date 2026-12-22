package io.throughline.agentcontext;

import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;

/**
 * 上下文存储的独立 Flyway 迁移。
 *
 * <p>不暴露 {@code Flyway} Bean，避免顶掉业务库 Spring Boot 的 Flyway 自动配置；
 * 迁移在 Bean 初始化完成后执行一次。
 */
public class AgentContextSchemaInitializer implements InitializingBean {

    /** 上下文存储使用的 schema。 */
    public static final String SCHEMA = "agentscope_runtime";

    private final DataSource dataSource;

    public AgentContextSchemaInitializer(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() {
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(SCHEMA)
                .defaultSchema(SCHEMA)
                .createSchemas(true)
                .locations("classpath:db/migration-agentscope")
                .load()
                .migrate();
    }
}
