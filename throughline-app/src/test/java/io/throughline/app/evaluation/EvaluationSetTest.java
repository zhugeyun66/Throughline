package io.throughline.app.evaluation;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

/**
 * M11 离线评测集：代表性 PRD 案例逐一检查确定性不变量，并把报告写入 target/evaluation-report.json。
 */
class EvaluationSetTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void evaluationSetSatisfiesAllDeterministicInvariantsAndWritesReport() throws Exception {
        JsonNode cases;
        try (InputStream stream = getClass().getResourceAsStream("/evaluation-set/cases.json")) {
            assertThat(stream).isNotNull();
            cases = MAPPER.readTree(stream);
        }

        EvaluationRunner.Report report = EvaluationRunner.run(cases);

        assertThat(cases).hasSize(4);
        assertThat(report.cases()).hasSize(4);
        assertThat(report.cases()).allSatisfy(result -> {
            assertThat(result.failures()).as("case %s", result.caseId()).isEmpty();
            assertThat(result.passed()).isTrue();
            assertThat(result.requirementCoverageRate()).isEqualTo(1.0);
            assertThat(result.unapprovedScopeAdditions()).isZero();
            assertThat(result.findingClosureRate()).isEqualTo(1.0);
            assertThat(result.openBlockerOrMajor()).isZero();
            assertThat(result.evidenceCoverageRate()).isEqualTo(1.0);
            assertThat(result.autoRevisionRounds()).isLessThanOrEqualTo(EvaluationRunner.MAX_AUTO_REVISION_ROUNDS);
            assertThat(result.exportClean()).isTrue();
            assertThat(result.traceable()).isTrue();
        });
        assertThat(report.summary())
                .containsEntry("cases", 4)
                .containsEntry("passed", 4)
                .containsEntry("failed", 0)
                .containsEntry("minRequirementCoverageRate", 1.0)
                .containsEntry("totalUnapprovedScopeAdditions", 0)
                .containsEntry("minFindingClosureRate", 1.0)
                .containsEntry("totalOpenBlockerOrMajor", 0)
                .containsEntry("maxAutoRevisionRounds", 2);

        Path output = Path.of("target", "evaluation-report.json");
        Files.createDirectories(output.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), report);
        assertThat(Files.readString(output)).contains("\"caseId\" : \"login-lockout\"")
                .contains("\"export-sanitization\"");
    }
}
