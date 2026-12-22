package io.throughline.agentcontext;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * 上下文存储集成测试的启动配置。
 */
@SpringBootApplication
@Import(AgentContextStoreConfiguration.class)
class AgentContextTestApplication {
}
