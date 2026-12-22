package io.throughline.agentscope.adapter;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * AgentScope 适配集成测试的启动配置。
 */
@SpringBootApplication
@Import(AgentScopeStateStoreConfiguration.class)
class AgentScopeTestApplication {
}
