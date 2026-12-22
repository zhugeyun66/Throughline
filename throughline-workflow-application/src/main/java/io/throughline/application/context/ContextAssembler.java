package io.throughline.application.context;

import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.AuthoringMode;
import io.throughline.application.input.ExpertConsultationInput;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.input.ProductDesignInput;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ConsultationTrigger;
import java.util.List;
import java.util.Objects;

/**
 * 上下文组装器：为每个角色生成最小必要输入包（技术方案 §9.3）。
 *
 * <p>隔离规则：
 * <ul>
 *   <li>需求分析可读澄清问答与候选条目，不读模板、PRD 与作者上下文。</li>
 *   <li>PRD 作者只读冻结需求、指定模板、已批准决策、作者侧专家意见与待处理问题。</li>
 *   <li>PRD 评审只读冻结需求、指定模板、PRD 正文、已批准决策与显式携带的上一轮问题；
 *       不继承作者上下文、不读澄清问答、不读未经批准的专家意见。</li>
 *   <li>产品需求专家按主题读取冻结需求、模板、当前草稿与已批准决策。</li>
 * </ul>
 */
public final class ContextAssembler {

    /** 角色规范版本，写入每个输入包。 */
    public static final String ROLE_SPEC_VERSION = "role-spec/1.0.0";

    /** 需求分析师输入包。 */
    public RequirementAnalysisInput assembleRequirementAnalysis(ContextMaterial material, String taskDescription) {
        Objects.requireNonNull(material, "material");
        ProjectBrief brief = requireBrief(material);
        RequirementBaseline current = material.latestBaseline().orElse(null);
        return new RequirementAnalysisInput(
                ROLE_SPEC_VERSION,
                requireText(taskDescription, "taskDescription"),
                brief.rawRequirement(),
                material.clarificationExchanges(),
                current == null ? null : current.version().toString(),
                current == null ? List.of() : current.items(),
                material.approvedDecisions(),
                ContractRef.REQUIREMENT_ANALYSIS);
    }

    /** 产品方案顾问输入包。 */
    public ProductDesignInput assembleProductDesign(ContextMaterial material, String topic, String question) {
        Objects.requireNonNull(material, "material");
        RequirementBaseline baseline = requireFrozenBaseline(material);
        return new ProductDesignInput(
                ROLE_SPEC_VERSION,
                requireText(topic, "topic"),
                requireText(question, "question"),
                baseline.items(),
                material.approvedDecisions(),
                ContractRef.PRODUCT_DESIGN_ADVICE);
    }

    /** PRD 作者输入包。 */
    public PrdAuthoringInput assembleAuthoring(
            ContextMaterial material,
            AuthoringMode mode,
            List<ReviewFinding> findingsToAddress,
            List<String> structureIssues) {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(mode, "mode");
        RequirementBaseline baseline = requireFrozenBaseline(material);
        TemplateVersion template = requireTemplate(material);
        List<ExpertConsultation> advice = material.consultations().stream()
                .filter(consultation -> consultation.disposition() == ExpertConsultation.Disposition.PENDING
                        || consultation.disposition() == ExpertConsultation.Disposition.ADOPTED)
                .toList();
        return new PrdAuthoringInput(
                ROLE_SPEC_VERSION,
                mode,
                baseline.version().toString(),
                baseline.items(),
                template,
                material.approvedDecisions(),
                advice,
                findingsToAddress == null ? List.of() : List.copyOf(findingsToAddress),
                material.latestPrd() == null ? null : material.latestPrd().version().toString(),
                material.latestPrd() == null ? null : material.latestPrd().content(),
                structureIssues == null ? List.of() : List.copyOf(structureIssues),
                ContractRef.PRD_DRAFT);
    }

    /** PRD 评审员输入包：评审隔离。 */
    public PrdReviewInput assembleReview(ContextMaterial material, int round) {
        Objects.requireNonNull(material, "material");
        if (round < 1) {
            throw new IllegalArgumentException("round 必须 >= 1");
        }
        RequirementBaseline baseline = requireFrozenBaseline(material);
        TemplateVersion template = requireTemplate(material);
        if (material.latestPrd() == null) {
            throw new ContextAssemblyException("评审必须提供待评审的 PRD 修订");
        }
        return new PrdReviewInput(
                ROLE_SPEC_VERSION,
                round,
                baseline.version().toString(),
                baseline.items(),
                template,
                material.latestPrd().version().toString(),
                material.latestPrd().content(),
                material.approvedDecisions(),
                material.openFindings().stream().map(VersionedFinding::finding).toList(),
                ContractRef.PRD_REVIEW);
    }

    /** 产品需求专家输入包。 */
    public ExpertConsultationInput assembleConsultation(
            ContextMaterial material, ConsultationTrigger trigger, String topic, String question) {
        Objects.requireNonNull(material, "material");
        Objects.requireNonNull(trigger, "trigger");
        RequirementBaseline baseline = requireFrozenBaseline(material);
        TemplateVersion template = requireTemplate(material);
        return new ExpertConsultationInput(
                ROLE_SPEC_VERSION,
                trigger,
                requireText(topic, "topic"),
                requireText(question, "question"),
                baseline.version().toString(),
                baseline.items(),
                template,
                material.latestPrd() == null ? null : material.latestPrd().version().toString(),
                material.latestPrd() == null ? null : material.latestPrd().content(),
                material.approvedDecisions(),
                ContractRef.EXPERT_CONSULTATION);
    }

    private ProjectBrief requireBrief(ContextMaterial material) {
        if (material.brief() == null) {
            throw new ContextAssemblyException("需求分析必须提供原始需求");
        }
        return material.brief();
    }

    private RequirementBaseline requireFrozenBaseline(ContextMaterial material) {
        RequirementBaseline baseline = material.boundBaseline().orElseThrow(
                () -> new ContextAssemblyException("工作流尚未绑定冻结需求基线"));
        if (baseline.status() != RequirementBaseline.Status.FROZEN) {
            throw new ContextAssemblyException(
                    "只能基于冻结的需求基线工作，当前版本 " + baseline.version() + " 状态为 " + baseline.status());
        }
        return baseline;
    }

    private TemplateVersion requireTemplate(ContextMaterial material) {
        TemplateVersion template = material.template();
        if (template == null) {
            throw new ContextAssemblyException("缺少工作流快照版本的模板包：" + material.templateVersion());
        }
        if (!template.version().equals(material.templateVersion())) {
            throw new ContextAssemblyException(
                    "模板版本 " + template.version() + " 与工作流快照版本 " + material.templateVersion() + " 不一致");
        }
        return template;
    }

    private static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }
}
