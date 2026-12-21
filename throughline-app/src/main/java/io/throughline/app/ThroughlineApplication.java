package io.throughline.app;

import io.throughline.persistence.PersistenceConfiguration;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Import;

/**
 * Throughline 可运行单体入口。
 *
 * <p>装配基础设施（Web、Actuator、JDBC、Flyway）与已落地的业务模块。
 */
@SpringBootApplication
@Import(PersistenceConfiguration.class)
public class ThroughlineApplication {

    public static void main(String[] args) {
        SpringApplication.run(ThroughlineApplication.class, args);
    }
}
