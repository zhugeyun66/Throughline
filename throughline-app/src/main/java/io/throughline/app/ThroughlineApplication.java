package io.throughline.app;

import io.throughline.agentscope.adapter.AgentScopeStateStoreConfiguration;
import io.throughline.persistence.PersistenceConfiguration;
import io.throughline.web.api.WebApiConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * Throughline 可运行单体入口。
 *
 * <p>装配基础设施（Web、Actuator、JDBC、Flyway）与已落地的业务模块：持久化、Agent 上下文存储、
 * AgentScope 适配与 Web API。
 */
@SpringBootApplication
@Import({
    PersistenceConfiguration.class,
    AgentScopeStateStoreConfiguration.class,
    WebApiConfiguration.class
})
public class ThroughlineApplication {

    public static void main(String[] args) {
        SpringApplication.run(ThroughlineApplication.class, args);
    }
}
