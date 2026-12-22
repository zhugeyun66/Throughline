package io.throughline.application.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.input.AuthoringMode;
import io.throughline.application.input.ExpertConsultationInput;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.input.ProductDesignInput;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.application.support.Json;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.ConsultationTrigger;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 上下文组装：每个角色只拿最小必要输入；评审与作者隔离（技术方案 §2.6、§9.3）。
 */
class ContextAssemblerTest {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final String AUTHOR_NOTE = "作者私有推理：先写登录再写导出";
    private static final String EXPERT_ADVICE = "专家原始论证：建议引入第三方风控";

    private final ContextAssembler assembler = new ContextAssembler();
    private final TemplateVersion template = StandardPrdTemplate.publish(NOW);
    private final RequirementBaseline frozen = RequirementBaseline.frozen(
            ArtifactVersion.of(ArtifactType.REQUIREMENT_BASELINE, 1, 0),
            List.of(
                    RequirementItem.confirmed("S-1", RequirementItem.Kind.SCOPE, "本期范围"),
                    RequirementItem.confirmed("N-1", RequirementItem.Kind.NON_GOAL, "非目标"),
                    RequirementItem.functional(
                            "F-1",
                            "用户可以登录",
                            RequirementItem.Source.USER_CONFIRMED,
                            new RequirementItem.AcceptanceCriterion("登录成功进入首页", true, false))),
            NOW);

    @Test
    void reviewInputExcludesAuthorContextClarificationAndExpertAdvice() {
        PrdReviewInput input = assembler.assembleReview(material(), 2);

        String serialized = Json.toJson(input);
        assertThat(serialized)
                .doesNotContain(AUTHOR_NOTE)
                .doesNotContain(EXPERT_ADVICE)
                .doesNotContain("澄清问题")
                .doesNotContain("authorPrivateNotes")
                .doesNotContain("clarificationHistory")
                .doesNotContain("expertAdvice");
        assertThat(input.round()).isEqualTo(2);
        assertThat(input.prdVersion()).isEqualTo("PRD-v1.0");
        assertThat(input.previousFindings())
                .singleElement()
                .satisfies(finding -> assertThat(finding.findingId()).isEqualTo("R-1"));
        assertThat(input.approvedDecisions())
                .singleElement()
                .satisfies(decision -> assertThat(decision.status()).isEqualTo(Decision.Status.APPROVED));
    }

    @Test
    void authoringInputCarriesTemplateAdviceAndFindingsWithoutClarification() {
        PrdAuthoringInput input = assembler.assembleAuthoring(material(), AuthoringMode.REVISE, List.of(), List.of("SECTION_EMPTY：章节为空"));

        assertThat(input.mode()).isEqualTo(AuthoringMode.REVISE);
        assertThat(input.template().version()).isEqualTo(template.version());
        assertThat(input.expertAdvice()).singleElement()
                .satisfies(consultation -> assertThat(consultation.consultationId()).isEqualTo("CONS-1"));
        assertThat(input.structureIssues()).containsExactly("SECTION_EMPTY：章节为空");
        assertThat(input.currentPrdVersion()).isEqualTo("PRD-v1.0");
        assertThat(Json.toJson(input)).doesNotContain(AUTHOR_NOTE).doesNotContain("澄清问题");
    }

    @Test
    void requirementAnalysisSeesClarificationAndCandidateItems() {
        RequirementAnalysisInput input = assembler.assembleRequirementAnalysis(material(), "梳理需求");

        assertThat(input.rawRequirement()).isEqualTo("原始需求");
        assertThat(input.clarificationHistory()).hasSize(1);
        assertThat(input.currentBaselineVersion()).isEqualTo("REQ-v1.0");
        assertThat(input.currentItems()).hasSize(3);
        assertThat(Json.toJson(input)).doesNotContain(AUTHOR_NOTE).doesNotContain(EXPERT_ADVICE);
    }

    @Test
    void expertAndAdvisorInputsUseFrozenBaseline() {
        ExpertConsultationInput expert = assembler.assembleConsultation(
                material(), ConsultationTrigger.PRE_DRAFT, "起草前会诊", "核心流程是否完整？");
        ProductDesignInput advisor = assembler.assembleProductDesign(material(), "登录方案", "是否引入第三方风控？");

        assertThat(expert.baselineVersion()).isEqualTo("REQ-v1.0");
        assertThat(expert.draftPrdVersion()).isEqualTo("PRD-v1.0");
        assertThat(advisor.baselineItems()).hasSize(3);
        assertThat(Json.toJson(expert)).doesNotContain(AUTHOR_NOTE);
    }

    @Test
    void reviewRequiresFrozenBaselineTemplateAndPrd() {
        RequirementBaseline candidate = RequirementBaseline.candidate(frozen.version(), frozen.items(), NOW);

        assertThatThrownBy(() -> assembler.assembleReview(withBaseline(candidate, template, prd()), 1))
                .isInstanceOf(ContextAssemblyException.class)
                .hasMessageContaining("冻结");
        assertThatThrownBy(() -> assembler.assembleReview(withBaseline(frozen, null, prd()), 1))
                .isInstanceOf(ContextAssemblyException.class)
                .hasMessageContaining("模板包");
        assertThatThrownBy(() -> assembler.assembleReview(withBaseline(frozen, otherVersionTemplate(), prd()), 1))
                .isInstanceOf(ContextAssemblyException.class)
                .hasMessageContaining("快照版本");
        assertThatThrownBy(() -> assembler.assembleReview(withBaseline(frozen, template, null), 1))
                .isInstanceOf(ContextAssemblyException.class)
                .hasMessageContaining("PRD");
        assertThatThrownBy(() -> assembler.assembleReview(material(), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void requirementAnalysisRequiresBrief() {
        ContextMaterial material = new ContextMaterial(
                UUID.randomUUID(), "project-1", template.version(), null, null, List.of(), List.of(frozen),
                template, prd(), List.of(), List.of(), List.of(), List.of());

        assertThatThrownBy(() -> assembler.assembleRequirementAnalysis(material, "梳理需求"))
                .isInstanceOf(ContextAssemblyException.class)
                .hasMessageContaining("原始需求");
    }

    @Test
    void materialExposesApprovedDecisionsAndBoundBaseline() {
        ContextMaterial material = material();

        assertThat(material.approvedDecisions()).hasSize(1);
        assertThat(material.boundBaseline()).isPresent();
        assertThat(material.latestBaseline()).isPresent();
    }

    private ContextMaterial material() {
        return withBaseline(frozen, template, prd());
    }

    private ContextMaterial withBaseline(
            RequirementBaseline baseline, TemplateVersion templateVersion, ArtifactRevision prdRevision) {
        return new ContextMaterial(
                UUID.randomUUID(),
                "project-1",
                template.version(),
                baseline.version().toString(),
                new ProjectBrief("project-1", "原始需求", NOW),
                List.of(new ClarificationExchange(
                        "EX-1", "Q-1", "澄清问题", "原因", List.of("选项"), "影响", "推荐", true, null, null, NOW, null)),
                List.of(baseline),
                templateVersion,
                prdRevision,
                List.of(new VersionedFinding(
                        ArtifactVersion.of(ArtifactType.PRD, 1, 0),
                        ReviewFinding.open(
                                "R-1",
                                ReviewFinding.Type.MISSING_EXCEPTION,
                                ReviewFinding.Severity.MAJOR,
                                Set.of("F-1"),
                                "PRD §F-01",
                                "缺少异常分支",
                                "补充异常分支",
                                NOW))),
                List.of(ExpertConsultation.create(
                        "CONS-1",
                        ConsultationTrigger.PRE_DRAFT,
                        "起草前会诊",
                        "核心流程是否完整？",
                        EXPERT_ADVICE,
                        "历史项目经验",
                        "范围可能扩大",
                        Set.of("F-1"),
                        Set.of("functional_requirements"),
                        true,
                        NOW)),
                List.of(Decision.pending(
                                "DEC-1",
                                Decision.Type.OPEN_ITEM_ACCEPTANCE,
                                "接受未决事项",
                                "已评估风险",
                                Set.of("F-1"),
                                null,
                                NOW)
                        .approve(ActorRole.PRODUCT_DECISION_MAKER, "owner", NOW)),
                List.of(AUTHOR_NOTE));
    }

    private static ArtifactRevision prd() {
        return ArtifactRevision.create(
                ArtifactType.PRD,
                ArtifactVersion.of(ArtifactType.PRD, 1, 0),
                "# PRD",
                Map.of("requirementBaseline", "REQ-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "首次编写",
                NOW);
    }

    private static TemplateVersion otherVersionTemplate() {
        return TemplateVersion.publish(
                "prd-standard",
                "TPL-v2.0",
                "# 骨架",
                List.of(new TemplateVersion.SectionRule(
                        "document_info",
                        "文档信息",
                        TemplateVersion.SectionRequirement.REQUIRED,
                        0,
                        null,
                        List.of())),
                "写作规范",
                "示例 PRD",
                List.of(),
                "升级版本",
                "TPL-v1.0",
                NOW);
    }
}
