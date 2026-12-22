package io.throughline.external;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.AgentRun;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * 受限进程传输：独立工作目录、运行配置、超时强制回收（技术方案 §11.2）。
 */
class ProcessExternalAgentTransportTest {

    private static final boolean WINDOWS = System.getProperty("os.name").toLowerCase().contains("win");

    private ExternalAgentRequest request(Duration timeout) {
        return new ExternalAgentRequest(
                "codex", "project-1", UUID.randomUUID(), AgentRun.Role.PRD_REVIEWER, "task-1", "key-1",
                timeout, "{\"requirement\":\"x\"}", Map.of("profile", "prd-review"));
    }

    @Test
    void writesInputAndConfigThenReadsOutput(@TempDir Path workRoot) throws Exception {
        Path script = writeScript(workRoot, """
                echo {"payload":"{\\"ok\\":true}"}
                """);
        ProcessExternalAgentTransport transport = new ProcessExternalAgentTransport(
                command(script), workRoot.resolve("runs"), Map.of("THROUGHLINE_TEST", "1"));

        ExternalAgentResponse response = transport.call(request(Duration.ofSeconds(20)));

        assertThat(response.payload()).contains("ok");
        assertThat(Files.list(workRoot.resolve("runs")).findAny()).isEmpty();
    }

    @Test
    void timeoutDestroysProcess(@TempDir Path workRoot) {
        List<String> command = WINDOWS
                ? List.of("powershell", "-NoProfile", "-Command", "Start-Sleep -Seconds 30")
                : List.of("sh", "-c", "sleep 30");
        ProcessExternalAgentTransport transport = new ProcessExternalAgentTransport(
                command, workRoot.resolve("runs"), Map.of());

        assertThatThrownBy(() -> transport.call(request(Duration.ofMillis(300))))
                .isInstanceOf(ExternalAgentException.class)
                .satisfies(thrown -> assertThat(((ExternalAgentException) thrown).kind())
                        .isEqualTo(ExternalAgentException.Kind.TIMEOUT));
    }

    @Test
    void nonZeroExitIsTransportFailure(@TempDir Path workRoot) throws Exception {
        Path script = writeScript(workRoot, WINDOWS ? "exit /b 3" : "exit 3");
        ProcessExternalAgentTransport transport = new ProcessExternalAgentTransport(
                command(script), workRoot.resolve("runs"), Map.of());

        assertThatThrownBy(() -> transport.call(request(Duration.ofSeconds(20))))
                .isInstanceOf(ExternalAgentException.class)
                .satisfies(thrown -> assertThat(((ExternalAgentException) thrown).kind())
                        .isEqualTo(ExternalAgentException.Kind.TRANSPORT));
    }

    @Test
    void environmentIsAllowlisted(@TempDir Path workRoot) throws Exception {
        Path script = writeScript(workRoot, WINDOWS
                ? "echo {\"payload\":\"%THROUGHLINE_TEST%\"}"
                : "echo \"{\\\"payload\\\":\\\"$THROUGHLINE_TEST\\\"}\"");
        ProcessExternalAgentTransport transport = new ProcessExternalAgentTransport(
                command(script), workRoot.resolve("runs"), Map.of("THROUGHLINE_TEST", "allowed"));

        ExternalAgentResponse response = transport.call(request(Duration.ofSeconds(20)));

        assertThat(response.payload()).contains("allowed");
    }

    private static List<String> command(Path script) {
        return WINDOWS
                ? List.of("cmd", "/c", script.toString())
                : List.of("sh", script.toString());
    }

    private static Path writeScript(Path root, String body) throws Exception {
        Path script = root.resolve(WINDOWS ? "agent.cmd" : "agent.sh");
        Files.writeString(script, body);
        return script;
    }
}
