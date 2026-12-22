package io.throughline.application.contract;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.support.Json;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.TemplateVersion;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 版本化契约校验：结构问题只报告不推进，任何一条问题都让当前步骤失败（技术方案 §5.3）。
 */
class ContractValidatorTest {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    private final ContractValidator validator = new ContractValidator();
    private final TemplateVersion template = StandardPrdTemplate.publish(NOW);

    @Test
    void allFiveContractsAreSupported() {
        ContractRegistry registry = new ContractRegistry();

        assertThat(List.of(
                        ContractRef.REQUIREMENT_ANALYSIS,
                        ContractRef.PRODUCT_DESIGN_ADVICE,
                        ContractRef.PRD_DRAFT,
                        ContractRef.PRD_REVIEW,
                        ContractRef.EXPERT_CONSULTATION))
                .allSatisfy(contract -> assertThat(registry.supports(contract)).isTrue());
        assertThat(registry.supports(new ContractRef("prd-draft", "9.9.9"))).isFalse();
        assertThat(registry.schema(ContractRef.PRD_DRAFT)).isPresent();
    }

    @Test
    void validPayloadsPassForEveryContract() {
        assertThat(validator.validate(
                        ContractRef.REQUIREMENT_ANALYSIS, Json.toJson(ClosedLoopScript.analysisReady())))
                .satisfies(result -> assertThat(result.passed()).isTrue());
        assertThat(validator.validate(ContractRef.PRD_DRAFT, Json.toJson(ClosedLoopScript.draft(template, "首次编写"))))
                .satisfies(result -> assertThat(result.passed()).isTrue());
        assertThat(validator.validate(ContractRef.PRD_REVIEW, Json.toJson(ClosedLoopScript.reviewWithDefect())))
                .satisfies(result -> assertThat(result.passed()).isTrue());
        assertThat(validator.validate(
                        ContractRef.EXPERT_CONSULTATION, Json.toJson(ClosedLoopScript.consultation())))
                .satisfies(result -> assertThat(result.passed()).isTrue());
    }

    @Test
    void missingFieldIsReported() {
        ContractValidationResult result = validator.validate(
                ContractRef.REQUIREMENT_ANALYSIS,
                "{\"contractVersion\":\"1.0.0\",\"summary\":\"缺少条目\"}");

        assertThat(result.passed()).isFalse();
        assertThat(result.hasCode("REQUIRED_FIELD_MISSING")).isTrue();
        assertThat(result.violations()).anySatisfy(violation ->
                assertThat(violation.pointer()).isEqualTo("$.items"));
    }

    @Test
    void unknownFieldIsReported() {
        ContractValidationResult result = validator.validate(
                ContractRef.EXPERT_CONSULTATION,
                Json.toJson(ClosedLoopScript.consultation()).replace("{\"contractVersion\"", "{\"extra\":1,\"contractVersion\""));

        assertThat(result.hasCode("UNKNOWN_FIELD")).isTrue();
    }

    @Test
    void enumMismatchIsReported() {
        String payload = Json.toJson(ClosedLoopScript.analysisReady()).replace("\"SCOPE\"", "\"NOT_A_KIND\"");

        ContractValidationResult result = validator.validate(ContractRef.REQUIREMENT_ANALYSIS, payload);

        assertThat(result.hasCode("ENUM_MISMATCH")).isTrue();
    }

    @Test
    void payloadMustBeJson() {
        assertThat(validator.validate(ContractRef.PRD_REVIEW, "不是 JSON").hasCode("PAYLOAD_NOT_JSON")).isTrue();
        assertThat(validator.validate(ContractRef.PRD_REVIEW, "  ").hasCode("EMPTY_PAYLOAD")).isTrue();
    }

    @Test
    void unsupportedContractVersionIsReported() {
        ContractValidationResult result = validator.validate(new ContractRef("prd-review", "2.0.0"), "{}");

        assertThat(result.hasCode("CONTRACT_VERSION_UNSUPPORTED")).isTrue();
    }

    @Test
    void declaredContractVersionMustMatch() {
        String payload = Json.toJson(ClosedLoopScript.analysisReady()).replace("\"1.0.0\"", "\"0.9.0\"");

        ContractValidationResult result = validator.validate(ContractRef.REQUIREMENT_ANALYSIS, payload);

        assertThat(result.hasCode("CONTRACT_VERSION_MISMATCH")).isTrue();
    }

    @Test
    void responseDeclarationMustMatchRequestedContract() {
        assertThat(validator.validateDeclaration(ContractRef.PRD_REVIEW, "prd-review", "1.0.0").passed()).isTrue();
        assertThat(validator.validateDeclaration(ContractRef.PRD_REVIEW, "prd-draft", "1.0.0")
                        .hasCode("CONTRACT_DECLARATION_MISMATCH"))
                .isTrue();
    }

    @Test
    void parseMapsValidatedPayload() {
        RequirementAnalysisResult result = validator.parse(
                ContractRef.REQUIREMENT_ANALYSIS,
                Json.toJson(ClosedLoopScript.analysisReady()),
                RequirementAnalysisResult.class);

        assertThat(result.items()).hasSize(3);
        assertThat(result.questions()).isEmpty();
    }

    @Test
    void parseRejectsPayloadWithUnknownField() {
        assertThatThrownBy(() -> validator.parse(
                        ContractRef.REQUIREMENT_ANALYSIS, "{\"unknown\":1}", RequirementAnalysisResult.class))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void contractRefRejectsBlankValues() {
        assertThatThrownBy(() -> new ContractRef(" ", "1.0.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ContractRef("prd-draft", " ")).isInstanceOf(IllegalArgumentException.class);
        assertThat(ContractRef.PRD_DRAFT.resourcePath()).isEqualTo("contracts/prd-draft-1.0.0.json");
        assertThat(ContractRef.PRD_DRAFT.toString()).isEqualTo("prd-draft:1.0.0");
    }

    @Test
    void validationResultReportsCodes() {
        ContractValidationResult failed = ContractValidationResult.failed(
                List.of(ContractViolation.of("$.a", "X", "说明")));

        assertThat(failed.passed()).isFalse();
        assertThat(failed.hasCode("X")).isTrue();
        assertThat(failed.violations().get(0).toString()).contains("$.a [X]");
        assertThat(ContractValidationResult.ok().passed()).isTrue();
    }
}
