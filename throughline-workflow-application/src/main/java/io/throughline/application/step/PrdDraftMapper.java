package io.throughline.application.step;

import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.PrdDraftResult;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.TemplateVersion;
import io.throughline.template.ImportNormalizer;
import io.throughline.template.TemplateRenderer;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PRD 编写 / 修订结果映射：渲染 Markdown、计算覆盖关系、处置专家意见并登记待批准的范围新增。
 *
 * <p>语义校验覆盖：接入方式与内容一致、章节键与模板一致、覆盖关系引用有效、专家意见可处置。
 * 渲染结果由模板引擎确定性产生，相同输入逐字一致。
 */
final class PrdDraftMapper {

    private PrdDraftMapper() {
    }

    /**
     * 映射结果。
     *
     * @param markdown      渲染或规范化后的 PRD Markdown
     * @param coverage      需求覆盖关系
     * @param consultations 处置后的专家咨询记录
     * @param scopeDecisions 超出版本范围、进入待批准区的决策项
     * @param violations    语义校验问题
     */
    record Mapped(
            String markdown,
            PrdCoverage coverage,
            List<ExpertConsultation> consultations,
            List<Decision> scopeDecisions,
            List<ContractViolation> violations) {
    }

    static Mapped map(
            PrdDraftResult result,
            TemplateVersion template,
            RequirementBaseline baseline,
            List<ExpertConsultation> consultations,
            ArtifactVersion prdVersion,
            Instant now) {
        List<ContractViolation> violations = new ArrayList<>();
        String markdown = renderMarkdown(result, template, violations);

        Map<String, Set<String>> coverageMap = new LinkedHashMap<>();
        Set<String> requirementIds = baseline.items().stream()
                .map(io.throughline.artifact.RequirementItem::itemId)
                .collect(java.util.stream.Collectors.toSet());
        List<PrdDraftResult.Coverage> coverage = result.coverage();
        for (int index = 0; index < coverage.size(); index++) {
            PrdDraftResult.Coverage entry = coverage.get(index);
            String pointer = "$.coverage[" + index + "]";
            if (!requirementIds.contains(entry.requirementId())) {
                violations.add(ContractViolation.of(
                        pointer + ".requirementId", "UNKNOWN_REQUIREMENT", "覆盖关系引用了冻结需求中不存在的编号：" + entry.requirementId()));
                continue;
            }
            if (coverageMap.containsKey(entry.requirementId())) {
                violations.add(ContractViolation.of(
                        pointer + ".requirementId", "DUPLICATE_COVERAGE", "同一需求重复声明覆盖关系：" + entry.requirementId()));
                continue;
            }
            for (String sectionKey : entry.sectionKeys()) {
                if (!template.sectionKeys().contains(sectionKey)) {
                    violations.add(ContractViolation.of(
                            pointer + ".sectionKeys", "UNKNOWN_SECTION", "覆盖关系引用了模板不包含的章节：" + sectionKey));
                }
            }
            coverageMap.put(entry.requirementId(), Set.copyOf(entry.sectionKeys()));
        }

        List<ExpertConsultation> updated = disposeAdvice(result, consultations, now, violations);
        List<Decision> scopeDecisions = registerScopeAdditions(result, prdVersion, now);

        if (!violations.isEmpty()) {
            return new Mapped(null, null, List.of(), List.of(), List.copyOf(violations));
        }
        return new Mapped(
                markdown,
                new PrdCoverage(prdVersion, coverageMap),
                updated,
                scopeDecisions,
                List.of());
    }

    private static String renderMarkdown(
            PrdDraftResult result, TemplateVersion template, List<ContractViolation> violations) {
        String mode = result.mode();
        if ("STRUCTURED".equals(mode)) {
            Map<String, String> sections = result.sections();
            if (sections == null || sections.isEmpty()) {
                violations.add(ContractViolation.of("$.sections", "SECTIONS_REQUIRED", "结构化模式必须按章节键返回内容"));
                return null;
            }
            if (result.markdown() != null && !result.markdown().isBlank()) {
                violations.add(ContractViolation.of("$.markdown", "MARKDOWN_NOT_ALLOWED", "结构化模式不能同时返回完整 Markdown"));
            }
            for (String key : template.sectionKeys()) {
                if (!sections.containsKey(key)) {
                    violations.add(ContractViolation.of("$.sections." + key, "SECTION_MISSING", "缺少模板章节内容：" + key));
                }
            }
            for (String key : sections.keySet()) {
                if (!template.sectionKeys().contains(key)) {
                    violations.add(ContractViolation.of("$.sections." + key, "UNKNOWN_SECTION", "模板不包含章节：" + key));
                }
            }
            if (!violations.isEmpty()) {
                return null;
            }
            try {
                return TemplateRenderer.render(template, result.documentTitle(), sections);
            } catch (RuntimeException e) {
                violations.add(ContractViolation.of("$.sections", "RENDER_FAILED", "模板渲染失败：" + e.getMessage()));
                return null;
            }
        }
        if ("IMPORT".equals(mode)) {
            if (result.markdown() == null || result.markdown().isBlank()) {
                violations.add(ContractViolation.of("$.markdown", "MARKDOWN_REQUIRED", "导入模式必须返回完整 Markdown"));
                return null;
            }
            if (result.sections() != null && !result.sections().isEmpty()) {
                violations.add(ContractViolation.of("$.sections", "SECTIONS_NOT_ALLOWED", "导入模式不能同时返回章节内容"));
            }
            try {
                return ImportNormalizer.normalizeShell(template, result.markdown());
            } catch (RuntimeException e) {
                violations.add(ContractViolation.of("$.markdown", "NORMALIZE_FAILED", "外壳规范化失败：" + e.getMessage()));
                return null;
            }
        }
        violations.add(ContractViolation.of("$.mode", "INVALID_MODE", "未知的接入方式：" + mode));
        return null;
    }

    private static List<ExpertConsultation> disposeAdvice(
            PrdDraftResult result,
            List<ExpertConsultation> consultations,
            Instant now,
            List<ContractViolation> violations) {
        List<ExpertConsultation> updated = new ArrayList<>();
        List<PrdDraftResult.AdviceDisposition> dispositions = result.expertAdviceDispositions();
        for (int index = 0; index < dispositions.size(); index++) {
            PrdDraftResult.AdviceDisposition disposition = dispositions.get(index);
            String pointer = "$.expertAdviceDispositions[" + index + "]";
            ExpertConsultation consultation = consultations.stream()
                    .filter(candidate -> candidate.consultationId().equals(disposition.consultationId()))
                    .findFirst()
                    .orElse(null);
            if (consultation == null) {
                violations.add(ContractViolation.of(
                        pointer + ".consultationId", "UNKNOWN_CONSULTATION", "处置引用了不存在的咨询：" + disposition.consultationId()));
                continue;
            }
            if (consultation.disposition() != ExpertConsultation.Disposition.PENDING
                    && consultation.disposition() != ExpertConsultation.Disposition.NEEDS_USER_DECISION) {
                continue;
            }
            if ("ADOPTED".equals(disposition.disposition()) && consultation.introducesNewDecision()) {
                violations.add(ContractViolation.of(
                        pointer + ".disposition",
                        "DECISION_REQUIRED",
                        "涉及新决策的专家意见必须先由用户批准，不能由作者直接采纳：" + disposition.consultationId()));
                continue;
            }
            try {
                updated.add("ADOPTED".equals(disposition.disposition())
                        ? consultation.adopt(disposition.reason(), now)
                        : consultation.reject(disposition.reason(), now));
            } catch (RuntimeException e) {
                violations.add(ContractViolation.of(pointer, "DISPOSITION_REJECTED", "处置失败：" + e.getMessage()));
            }
        }
        return updated;
    }

    private static List<Decision> registerScopeAdditions(
            PrdDraftResult result, ArtifactVersion prdVersion, Instant now) {
        List<Decision> decisions = new ArrayList<>();
        List<PrdDraftResult.ScopeAddition> additions = result.scopeAdditions();
        for (int index = 0; index < additions.size(); index++) {
            PrdDraftResult.ScopeAddition addition = additions.get(index);
            decisions.add(Decision.pending(
                    "DEC-SCOPE-" + prdVersion + "-" + (index + 1),
                    Decision.Type.SCOPE_ADDITION,
                    addition.description(),
                    addition.reason(),
                    Set.of(),
                    null,
                    now));
        }
        return decisions;
    }
}
