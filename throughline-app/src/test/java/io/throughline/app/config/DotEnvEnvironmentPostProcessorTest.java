package io.throughline.app.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class DotEnvEnvironmentPostProcessorTest {

    @Test
    void parsesUtf8ValuesQuotesExportPrefixCommentsAndUnicodeEscapes() {
        Map<String, String> values = DotEnvEnvironmentPostProcessor.parse(List.of(
                "# 注释",
                "",
                "THROUGHLINE_DB_URL=jdbc:postgresql://host:5432/throughline",
                "export THROUGHLINE_SECURITY_MEMBERS_0_PROJECT=软件开发流程",
                "THROUGHLINE_SECURITY_MEMBERS_0_ACTOR='ytk'",
                "INVALID KEY=ignored",
                "NO_EQUALS_LINE",
                "THROUGHLINE_ESCAPED=\\u8f6f\\u4ef6"));

        assertThat(values)
                .containsEntry("THROUGHLINE_DB_URL", "jdbc:postgresql://host:5432/throughline")
                .containsEntry("THROUGHLINE_SECURITY_MEMBERS_0_PROJECT", "软件开发流程")
                .containsEntry("THROUGHLINE_SECURITY_MEMBERS_0_ACTOR", "ytk")
                .containsEntry("THROUGHLINE_ESCAPED", "软件")
                .doesNotContainKeys("INVALID KEY", "NO_EQUALS_LINE")
                .hasSize(4);
    }
}
