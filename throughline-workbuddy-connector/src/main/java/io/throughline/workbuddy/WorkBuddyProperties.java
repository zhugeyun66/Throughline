package io.throughline.workbuddy;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * WorkBuddy 连接器配置（技术方案 §11.3）。
 *
 * @param enabled     是否启用
 * @param transport   传输方式：http / process / manual
 * @param endpoint    HTTP 端点
 * @param authHeader  认证头值，应来自环境变量或密钥服务
 * @param command     进程命令模板
 * @param workDir     进程工作目录根路径
 * @param environment 进程环境变量白名单
 * @param handoffRoot 交接包根目录
 * @param maxAttempts 最大尝试次数
 * @param timeout     单次调用超时
 */
@ConfigurationProperties(prefix = "throughline.workbuddy")
public record WorkBuddyProperties(
        boolean enabled,
        String transport,
        String endpoint,
        String authHeader,
        List<String> command,
        String workDir,
        Map<String, String> environment,
        String handoffRoot,
        Integer maxAttempts,
        Duration timeout) {

    public WorkBuddyProperties {
        command = command == null ? List.of() : List.copyOf(command);
        environment = environment == null ? Map.of() : Map.copyOf(environment);
        maxAttempts = maxAttempts == null || maxAttempts < 1 ? 3 : maxAttempts;
        timeout = timeout == null ? Duration.ofMinutes(10) : timeout;
    }
}
