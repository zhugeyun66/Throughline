package io.throughline.persistence;

import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * 持久化模块集成测试的启动配置。
 */
@SpringBootApplication
@Import(PersistenceConfiguration.class)
class PersistenceTestApplication {
}
