package io.prdloom.app;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * PrdLoom 可运行单体入口。
 *
 * <p>M0 阶段只装配基础设施（Web、Actuator、JDBC、Flyway），业务模块在后续里程碑加入。
 */
@SpringBootApplication
public class PrdLoomApplication {

    public static void main(String[] args) {
        SpringApplication.run(PrdLoomApplication.class, args);
    }
}