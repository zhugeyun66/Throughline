package io.throughline.artifact;

import io.throughline.workflow.AcceptanceReadiness;
import java.util.Collection;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 验收条件判定（技术方案 §7.8）：全部满足后才能导出。
 *
 * <p>输入是冻结需求基线、PRD 覆盖关系、评审问题与用户决策；输出是工作流门禁使用的
 * {@link AcceptanceReadiness}。
 */
public final class AcceptanceEvaluator {

    private AcceptanceEvaluator() {
    }

    public static AcceptanceReadiness evaluate(
            RequirementBaseline baseline,
            PrdCoverage coverage,
            Collection<ReviewFinding> findings,
            Collection<Decision> decisions) {
        Objects.requireNonNull(baseline, "baseline");
        Objects.requireNonNull(coverage, "coverage");
        Objects.requireNonNull(findings, "findings");
        Objects.requireNonNull(decisions, "decisions");

        int openBlockers = (int) findings.stream()
                .filter(finding -> finding.severity() == ReviewFinding.Severity.BLOCKER)
                .filter(ReviewFinding::blocksAcceptance)
                .count();
        int openMajors = (int) findings.stream()
                .filter(finding -> finding.severity() == ReviewFinding.Severity.MAJOR)
                .filter(ReviewFinding::blocksAcceptance)
                .count();
        int uncoveredConfirmedRequirements = (int) baseline.confirmedItems().stream()
                .filter(item -> !coverage.covers(item.itemId()))
                .count();
        int unapprovedScopeAdditions = (int) findings.stream()
                .filter(finding -> finding.type() == ReviewFinding.Type.SCOPE_CREEP)
                .filter(ReviewFinding::isOpen)
                .count();
        int unresolvedContradictions = (int) findings.stream()
                .filter(finding -> finding.type() == ReviewFinding.Type.INCONSISTENCY)
                .filter(ReviewFinding::isOpen)
                .count();
        Set<String> acceptedOpenItems = decisions.stream()
                .filter(Decision::isApproved)
                .filter(decision -> decision.type() == Decision.Type.OPEN_ITEM_ACCEPTANCE)
                .flatMap(decision -> decision.relatedRequirementIds().stream())
                .collect(Collectors.toSet());
        int blockingOpenItems = (int) baseline.openItems().stream()
                .filter(item -> !acceptedOpenItems.contains(item.itemId()))
                .count();

        return new AcceptanceReadiness(
                openBlockers,
                openMajors,
                uncoveredConfirmedRequirements,
                unapprovedScopeAdditions,
                unresolvedContradictions,
                blockingOpenItems);
    }
}