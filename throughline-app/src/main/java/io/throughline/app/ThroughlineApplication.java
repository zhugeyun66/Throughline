package io.throughline.app;

import io.throughline.agentscope.adapter.AgentScopeStateStoreConfiguration;
import io.throughline.codex.CodexConnectorConfiguration;
import io.throughline.observability.ObservabilityConfiguration;
import io.throughline.persistence.PersistenceConfiguration;
import io.throughline.springai.config.SpringAiSupportConfiguration;
import io.throughline.web.api.WebApiConfiguration;
import io.throughline.workbuddy.WorkBuddyConnectorConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * Throughline 可运行单体入口。
 *
 * <p>装配基础设施（Web、Actuator、JDBC、Flyway）与已落地的业务模块：持久化、Agent 上下文存储、
 * AgentScope 适配、Web API 与外部 Agent 连接器。连接器按配置启用，未启用时不注册任何角色端口。
 */
@SpringBootApplication
@Import({
    PersistenceConfiguration.class,
    AgentScopeStateStoreConfiguration.class,
    WebApiConfiguration.class,
    CodexConnectorConfiguration.class,
    WorkBuddyConnectorConfiguration.class,
    AgentWorkflowConfiguration.class,
    SpringAiSupportConfiguration.class,
    ObservabilityConfiguration.class
})
public class ThroughlineApplication {

    public static void main(String[] args) {
        SpringApplication.run(ThroughlineApplication.class, args);
    }
}
