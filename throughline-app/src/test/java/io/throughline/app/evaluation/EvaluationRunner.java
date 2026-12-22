package io.throughline.app.evaluation;

import com.fasterxml.jackson.databind.JsonNode;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.template.export.ExportMetadata;
import io.throughline.template.export.PrdMarkdownExporter;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 离线评测集运行器（技术方案 §17）：用确定性不变量评估代表性 PRD 案例，不比较逐字输出。
 *
 * <p>评估维度：需求覆盖率、未经批准的范围新增、评审问题关闭率、MAJOR/BLOCKER 证据完整度、
 * 自动修订轮次上限、导出文件干净度与可追溯版本信息。
 */
public final class EvaluationRunner {

    public static final int MAX_AUTO_REVISION_ROUNDS = 3;

    private static final Pattern PRD_ENTRY = Pattern.compile("(?m)^###\\s+([A-Z]+-\\d+)\\b");
    private static final Pattern SECTION_ANCHOR = Pattern.compile("\\{#([a-z][a-z0-9_]*)}");
    private static final Instant EXPORTED_AT = Instant.parse("2026-12-22T00:00:00Z");

    private EvaluationRunner() {
    }

    /**
     * 单个案例评测结果。
     */
    public record CaseResult(
            String caseId,
            String title,
            boolean passed,
            List<String> failures,
            double requirementCoverageRate,
            int unapprovedScopeAdditions,
            double findingClosureRate,
            int openBlockerOrMajor,
            double evidenceCoverageRate,
            int autoRevisionRounds,
            boolean exportClean,
            boolean traceable) {
    }

    /**
     * 评测报告。
     */
    public record Report(List<CaseResult> cases, Map<String, Object> summary) {
    }

    /** 运行评测集（JSON 数组）。 */
    public static Report run(JsonNode cases) {
        List<CaseResult> results = new ArrayList<>();
        for (JsonNode item : cases) {
            results.add(evaluate(item));
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        int passed = (int) results.stream().filter(CaseResult::passed).count();
        summary.put("cases", results.size());
        summary.put("passed", passed);
        summary.put("failed", results.size() - passed);
        summary.put("minRequirementCoverageRate",
                results.stream().mapToDouble(CaseResult::requirementCoverageRate).min().orElse(0.0));
        summary.put("totalUnapprovedScopeAdditions",
                results.stream().mapToInt(CaseResult::unapprovedScopeAdditions).sum());
        summary.put("minFindingClosureRate",
                results.stream().mapToDouble(CaseResult::findingClosureRate).min().orElse(1.0));
        summary.put("totalOpenBlockerOrMajor",
                results.stream().mapToInt(CaseResult::openBlockerOrMajor).sum());
        summary.put("maxAutoRevisionRounds",
                results.stream().mapToInt(CaseResult::autoRevisionRounds).max().orElse(0));
        return new Report(List.copyOf(results), java.util.Collections.unmodifiableMap(summary));
    }

    private static CaseResult evaluate(JsonNode item) {
        String caseId = item.path("caseId").asText();
        String title = item.path("title").asText();
        String prdMarkdown = item.path("prdMarkdown").asText();
        List<String> failures = new ArrayList<>();

        Set<String> confirmedFunctionalIds = new LinkedHashSet<>();
        for (JsonNode requirement : item.path("requirements")) {
            if ("FUNCTIONAL".equals(requirement.path("kind").asText())
                    && requirement.path("confirmed").asBoolean()) {
                confirmedFunctionalIds.add(normalizeId(requirement.path("id").asText()));
            }
        }
        Map<String, Set<String>> coverage = new LinkedHashMap<>();
        item.path("coverage").fields().forEachRemaining(entry -> {
            Set<String> sections = new LinkedHashSet<>();
            entry.getValue().forEach(section -> sections.add(section.asText()));
            coverage.put(normalizeId(entry.getKey()), sections);
        });
        Set<String> prdSections = new LinkedHashSet<>();
        Matcher anchorMatcher = SECTION_ANCHOR.matcher(prdMarkdown);
        while (anchorMatcher.find()) {
            prdSections.add(anchorMatcher.group(1));
        }
        int covered = 0;
        for (String requirementId : confirmedFunctionalIds) {
            Set<String> sections = coverage.getOrDefault(requirementId, Set.of());
            boolean coveredByExistingSection = sections.stream().anyMatch(prdSections::contains);
            if (coveredByExistingSection) {
                covered++;
            } else {
                failures.add("需求 " + requirementId + " 未被 PRD 章节覆盖");
            }
        }
        double requirementCoverageRate = confirmedFunctionalIds.isEmpty()
                ? 1.0
                : (double) covered / confirmedFunctionalIds.size();

        Set<String> prdEntryIds = new LinkedHashSet<>();
        Matcher entryMatcher = PRD_ENTRY.matcher(prdMarkdown);
        while (entryMatcher.find()) {
            prdEntryIds.add(normalizeId(entryMatcher.group(1)));
        }
        int unapprovedScopeAdditions = 0;
        for (String entryId : prdEntryIds) {
            if (!confirmedFunctionalIds.contains(entryId)) {
                unapprovedScopeAdditions++;
                failures.add("PRD 条目 " + entryId + " 未对应冻结需求，疑似未经批准的范围新增");
            }
        }

        int totalFindings = 0;
        int closedFindings = 0;
        int openBlockerOrMajor = 0;
        int evidenceRequired = 0;
        int evidencePresent = 0;
        for (JsonNode finding : item.path("findings")) {
            totalFindings++;
            String status = finding.path("status").asText();
            String severity = finding.path("severity").asText();
            if ("RESOLVED".equals(status) || "WITHDRAWN".equals(status)) {
                closedFindings++;
            }
            if (("BLOCKER".equals(severity) || "MAJOR".equals(severity))
                    && !("RESOLVED".equals(status) || "WITHDRAWN".equals(status))) {
                openBlockerOrMajor++;
                failures.add("存在未关闭的 " + severity + " 评审问题：" + finding.path("id").asText());
            }
            if ("BLOCKER".equals(severity) || "MAJOR".equals(severity)) {
                evidenceRequired++;
                if (!finding.path("evidence").asText("").isBlank()) {
                    evidencePresent++;
                } else {
                    failures.add("BLOCKER/MAJOR 评审问题缺少 PRD 依据：" + finding.path("id").asText());
                }
            }
        }
        double findingClosureRate = totalFindings == 0 ? 1.0 : (double) closedFindings / totalFindings;
        double evidenceCoverageRate = evidenceRequired == 0 ? 1.0 : (double) evidencePresent / evidenceRequired;

        boolean pendingHighPrivilege = false;
        for (JsonNode decision : item.path("decisions")) {
            String type = decision.path("type").asText();
            String status = decision.path("status").asText();
            if (("BASELINE_CHANGE".equals(type) || "SCOPE_ADDITION".equals(type) || "RISK_ACCEPTANCE".equals(type))
                    && "PENDING".equals(status)) {
                pendingHighPrivilege = true;
                failures.add("高权限决策仍待决定：" + decision.path("id").asText());
            }
        }

        int autoRevisionRounds = item.path("autoRevisionRounds").asInt();
        if (autoRevisionRounds > MAX_AUTO_REVISION_ROUNDS) {
            failures.add("自动修订轮次超过上限：" + autoRevisionRounds);
        }

        String exported = PrdMarkdownExporter.export(prdMarkdown, new ExportMetadata(
                ArtifactVersion.parse("PRD-v1.1"), "REQ-v1.0", "TPL-v1.0", EXPORTED_AT,
                "0".repeat(64)));
        String lowerExported = exported.toLowerCase(Locale.ROOT);
        boolean exportClean = !lowerExported.contains("<script")
                && !lowerExported.contains("<!--")
                && !lowerExported.contains("onclick=")
                && !lowerExported.contains("javascript:")
                && !lowerExported.contains("</span");
        if (!exportClean) {
            failures.add("导出文件包含未清洗的脚本、注释、事件处理器或危险链接");
        }
        boolean traceable = exported.contains("> - PRD 版本：PRD-v1.1")
                && exported.contains("> - 需求基线版本：REQ-v1.0")
                && exported.contains("> - 模板版本：TPL-v1.0")
                && exported.contains("> - 导出时间：2026-12-22T00:00:00Z")
                && exported.contains("> - 内容 SHA-256：");
        if (!traceable) {
            failures.add("导出文件缺少可追溯版本信息");
        }
        if (!pendingHighPrivilege && autoRevisionRounds <= MAX_AUTO_REVISION_ROUNDS
                && requirementCoverageRate < 1.0) {
            failures.add("需求覆盖率不足：" + requirementCoverageRate);
        }
        return new CaseResult(
                caseId, title, failures.isEmpty(), List.copyOf(failures), requirementCoverageRate,
                unapprovedScopeAdditions, findingClosureRate, openBlockerOrMajor, evidenceCoverageRate,
                autoRevisionRounds, exportClean, traceable);
    }

    private static String normalizeId(String id) {
        String trimmed = id.trim().toUpperCase(Locale.ROOT);
        int dash = trimmed.lastIndexOf('-');
        if (dash <= 0 || dash == trimmed.length() - 1) {
            return trimmed;
        }
        try {
            int number = Integer.parseInt(trimmed.substring(dash + 1));
            return trimmed.substring(0, dash + 1) + number;
        } catch (NumberFormatException e) {
            return trimmed;
        }
    }
}
