package io.throughline.template.export;

import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ReviewFinding;
import java.time.Instant;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * 评审摘要单独导出（技术方案 §7.8）：只包含评审问题与用户决策，
 * 不包含 Agent 私有推理、澄清对话或未批准专家意见正文；所有字段按纯文本转义后写入。
 */
public final class ReviewSummaryExporter {

    private ReviewSummaryExporter() {
    }

    /**
     * 评审摘要输入。
     *
     * @param exportedPrdVersion         已导出的 PRD 版本
     * @param requirementBaselineVersion 需求基线版本
     * @param templateVersion            模板版本
     * @param exportedAt                 导出时间
     * @param findingsByPrdVersion       按 PRD 版本归档的全部评审问题
     * @param decisions                  全部用户决策
     */
    public record Input(
            ArtifactVersion exportedPrdVersion,
            String requirementBaselineVersion,
            String templateVersion,
            Instant exportedAt,
            Map<ArtifactVersion, List<ReviewFinding>> findingsByPrdVersion,
            List<Decision> decisions) {

        public Input {
            Objects.requireNonNull(exportedPrdVersion, "exportedPrdVersion");
            requireText(requirementBaselineVersion, "requirementBaselineVersion");
            requireText(templateVersion, "templateVersion");
            Objects.requireNonNull(exportedAt, "exportedAt");
            findingsByPrdVersion = copyFindings(findingsByPrdVersion);
            decisions = decisions == null ? List.of() : List.copyOf(decisions);
        }

        private static Map<ArtifactVersion, List<ReviewFinding>> copyFindings(
                Map<ArtifactVersion, List<ReviewFinding>> findings) {
            Map<ArtifactVersion, List<ReviewFinding>> copy = new LinkedHashMap<>();
            if (findings != null) {
                findings.forEach((version, list) -> copy.put(
                        Objects.requireNonNull(version, "prdVersion"),
                        list == null ? List.of() : List.copyOf(list)));
            }
            return copy;
        }

        private static void requireText(String value, String name) {
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException(name + " 不能为空");
            }
        }
    }

    /** 渲染评审摘要 Markdown。 */
    public static String render(Input input) {
        Objects.requireNonNull(input, "input");
        StringBuilder out = new StringBuilder();
        out.append("# 评审摘要\n\n");
        out.append("> **导出信息**\n")
                .append(">\n")
                .append("> - 导出 PRD 版本：")
                .append(MarkdownSanitizer.plainText(input.exportedPrdVersion().toString()))
                .append('\n')
                .append("> - 需求基线版本：")
                .append(MarkdownSanitizer.plainText(input.requirementBaselineVersion()))
                .append('\n')
                .append("> - 模板版本：")
                .append(MarkdownSanitizer.plainText(input.templateVersion()))
                .append('\n')
                .append("> - 导出时间：")
                .append(input.exportedAt())
                .append("\n\n");
        appendFindings(out, input.findingsByPrdVersion());
        appendDecisions(out, input.decisions());
        return out.toString().stripTrailing() + "\n";
    }

    private static void appendFindings(
            StringBuilder out, Map<ArtifactVersion, List<ReviewFinding>> findingsByPrdVersion) {
        out.append("## 评审问题\n\n");
        Map<ArtifactVersion, List<ReviewFinding>> sorted = new TreeMap<>(findingsByPrdVersion);
        boolean any = sorted.values().stream().anyMatch(list -> !list.isEmpty());
        if (!any) {
            out.append("无评审问题。\n\n");
            return;
        }
        for (Map.Entry<ArtifactVersion, List<ReviewFinding>> entry : sorted.entrySet()) {
            if (entry.getValue().isEmpty()) {
                continue;
            }
            out.append("### ").append(entry.getKey()).append("\n\n");
            entry.getValue().stream()
                    .sorted(Comparator.comparing(ReviewFinding::findingId))
                    .forEach(finding -> appendFinding(out, finding));
        }
    }

    private static void appendFinding(StringBuilder out, ReviewFinding finding) {
        out.append("- **")
                .append(MarkdownSanitizer.plainText(finding.findingId()))
                .append("**（")
                .append(finding.severity())
                .append(" / ")
                .append(finding.type())
                .append(" / ")
                .append(finding.status())
                .append("）\n");
        if (!finding.relatedRequirementIds().isEmpty()) {
            out.append("  - 关联需求：")
                    .append(MarkdownSanitizer.plainText(String.join(
                            "、", finding.relatedRequirementIds().stream().sorted().toList())))
                    .append('\n');
        }
        out.append("  - 问题说明：").append(MarkdownSanitizer.plainText(finding.description())).append('\n');
        appendOptional(out, "PRD 依据", finding.prdEvidence());
        appendOptional(out, "修订建议", finding.suggestion());
        appendOptional(out, "处理结论", finding.resolution());
    }

    private static void appendDecisions(StringBuilder out, List<Decision> decisions) {
        out.append("## 用户决策\n\n");
        if (decisions.isEmpty()) {
            out.append("无用户决策。\n");
            return;
        }
        decisions.stream()
                .sorted(Comparator.comparing(Decision::createdAt).thenComparing(Decision::decisionId))
                .forEach(decision -> appendDecision(out, decision));
    }

    private static void appendDecision(StringBuilder out, Decision decision) {
        out.append("- **")
                .append(MarkdownSanitizer.plainText(decision.decisionId()))
                .append("**（")
                .append(decision.type())
                .append(" / ")
                .append(decision.status())
                .append("）\n");
        out.append("  - 摘要：").append(MarkdownSanitizer.plainText(decision.summary())).append('\n');
        appendOptional(out, "依据", decision.rationale());
        if (!decision.relatedRequirementIds().isEmpty()) {
            out.append("  - 关联需求：")
                    .append(MarkdownSanitizer.plainText(String.join(
                            "、", decision.relatedRequirementIds().stream().sorted().collect(Collectors.toList()))))
                    .append('\n');
        }
        if (decision.decidedBy() != null) {
            out.append("  - 决定人：")
                    .append(MarkdownSanitizer.plainText(decision.decidedBy()))
                    .append(decision.decidedByRole() == null ? "" : "（" + decision.decidedByRole() + "）")
                    .append('\n');
        }
    }

    private static void appendOptional(StringBuilder out, String label, String value) {
        String plain = MarkdownSanitizer.plainText(value);
        if (!plain.isEmpty()) {
            out.append("  - ").append(label).append("：").append(plain).append('\n');
        }
    }
}
