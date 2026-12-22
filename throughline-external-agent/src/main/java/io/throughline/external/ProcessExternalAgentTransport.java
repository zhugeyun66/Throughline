package io.throughline.external;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/**
 * 受限进程传输：以本地 CLI 形式调用外部 Agent（技术方案 §11.2）。
 *
 * <p>约束：
 * <ul>
 *   <li>每次运行使用独立临时工作目录，只写入输入文件与运行配置；</li>
 *   <li>环境变量按白名单注入，不下发数据库凭据；</li>
 *   <li>超时或取消时强制销毁进程，不留“运行中”伪状态；</li>
 *   <li>退出码非零视为传输失败。</li>
 * </ul>
 *
 * <p>命令模板支持占位符：{@code {workDir}}、{@code {inputFile}}、{@code {configFile}}、{@code {outputFile}}。
 */
public final class ProcessExternalAgentTransport implements ExternalAgentTransport {

    private final List<String> commandTemplate;
    private final Path workRoot;
    private final Map<String, String> environment;

    public ProcessExternalAgentTransport(List<String> commandTemplate, Path workRoot, Map<String, String> environment) {
        if (commandTemplate == null || commandTemplate.isEmpty()) {
            throw new IllegalArgumentException("命令模板不能为空");
        }
        this.commandTemplate = List.copyOf(commandTemplate);
        this.workRoot = Objects.requireNonNull(workRoot, "workRoot");
        this.environment = environment == null ? Map.of() : Map.copyOf(environment);
    }

    @Override
    public ExternalAgentResponse call(ExternalAgentRequest request) {
        Path workDir = null;
        Process process = null;
        try {
            Files.createDirectories(workRoot);
            workDir = Files.createTempDirectory(workRoot, "run-");
            Path inputFile = workDir.resolve("input.json");
            Path configFile = workDir.resolve("run-config.json");
            Path outputFile = workDir.resolve("output.json");
            Files.writeString(inputFile, request.inputPackage(), StandardCharsets.UTF_8);
            Files.writeString(configFile, ExternalAgentJson.toJson(request.runConfig()), StandardCharsets.UTF_8);

            ProcessBuilder builder = new ProcessBuilder(resolve(workDir, inputFile, configFile, outputFile));
            builder.directory(workDir.toFile());
            builder.environment().clear();
            builder.environment().putAll(environment);
            builder.redirectErrorStream(false);

            process = builder.start();
            boolean finished = process.waitFor(request.timeout().toMillis(), TimeUnit.MILLISECONDS);
            if (!finished) {
                destroy(process);
                throw new ExternalAgentException(
                        ExternalAgentException.Kind.TIMEOUT, "外部 Agent 进程超时，已强制回收");
            }
            if (process.exitValue() != 0) {
                throw new ExternalAgentException(
                        ExternalAgentException.Kind.TRANSPORT, "外部 Agent 进程退出码 " + process.exitValue());
            }
            String payload = Files.exists(outputFile)
                    ? Files.readString(outputFile, StandardCharsets.UTF_8)
                    : new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (payload.isBlank()) {
                throw new ExternalAgentException(ExternalAgentException.Kind.UNRECOVERABLE, "外部 Agent 进程没有返回结果");
            }
            return ExternalAgentResponse.of(payload);
        } catch (IOException e) {
            throw new ExternalAgentException(
                    ExternalAgentException.Kind.TRANSPORT, "外部 Agent 进程调用失败：" + e.getMessage(), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            destroy(process);
            throw new ExternalAgentException(ExternalAgentException.Kind.CANCELLED, "外部 Agent 进程被取消，已强制回收", e);
        } finally {
            destroy(process);
            deleteRecursively(workDir);
        }
    }

    private List<String> resolve(Path workDir, Path inputFile, Path configFile, Path outputFile) {
        return commandTemplate.stream()
                .map(argument -> argument
                        .replace("{workDir}", workDir.toString())
                        .replace("{inputFile}", inputFile.toString())
                        .replace("{configFile}", configFile.toString())
                        .replace("{outputFile}", outputFile.toString()))
                .toList();
    }

    private static void destroy(Process process) {
        if (process != null && process.isAlive()) {
            process.destroyForcibly();
        }
    }

    private static void deleteRecursively(Path path) {
        if (path == null || !Files.exists(path)) {
            return;
        }
        try (var stream = Files.walk(path)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(entry -> {
                try {
                    Files.deleteIfExists(entry);
                } catch (IOException ignored) {
                    // 清理失败不影响结果，工作目录由运维策略定期回收
                }
            });
        } catch (IOException ignored) {
            // 同上
        }
    }

    /** 超时上限保护：调用方应在请求里给出超时。 */
    public static Duration requireTimeout(ExternalAgentRequest request) {
        return Objects.requireNonNull(request.timeout(), "timeout");
    }
}
