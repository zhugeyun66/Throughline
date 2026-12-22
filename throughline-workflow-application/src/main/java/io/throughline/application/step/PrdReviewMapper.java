package io.throughline.application.step;

import io.throughline.application.context.VersionedFinding;
import io.throughline.application.contract.ContractViolation;
import io.throughline.application.contract.PrdReviewResult;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 评审结果映射：关闭、撤回或重新提出上一轮问题，并生成本轮问题。
 *
 * <p>语义校验要求上一轮每个未关闭问题都被显式处理（技术方案 §9.4：复查必须显式携带上一轮问题），
 * BLOCKER 与 MAJOR 必须带可核对依据，关联需求必须存在于冻结基线。
 */
final class PrdReviewMapper {

    private PrdReviewMapper() {
    }

    /**
     * 映射结果。
     *
     * @param findings    需要落库的评审问题（带所属 PRD 版本）
     * @param openAfter   本轮处理后仍未关闭的问题，用于验收条件判定
     * @param violations  语义校验问题
     */
    record Mapped(List<VersionedFinding> findings, List<ReviewFinding> openAfter, List<ContractViolation> violations) {
    }

    static Mapped map(
            PrdReviewResult result,
            List<VersionedFinding> previousOpen,
            ArtifactVersion prdVersion,
            RequirementBaseline baseline,
            Instant now) {
        List<ContractViolation> violations = new ArrayList<>();
        Set<String> requirementIds = baseline.items().stream()
                .map(RequirementItem::itemId)
                .collect(Collectors.toSet());

        Map<String, VersionedFinding> previous = new LinkedHashMap<>();
        for (VersionedFinding versioned : previousOpen) {
            previous.put(versioned.finding().findingId(), versioned);
        }

        Set<String> addressed = new HashSet<>();
        List<VersionedFinding> toSave = new ArrayList<>();
        List<ReviewFinding> openAfter = new ArrayList<>();

        List<PrdReviewResult.Resolution> resolved = result.resolvedFindings();
        for (int index = 0; index < resolved.size(); index++) {
            PrdReviewResult.Resolution resolution = resolved.get(index);
            String pointer = "$.resolvedFindings[" + index + "]";
            VersionedFinding versioned = previous.get(resolution.findingId());
            if (versioned == null) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "UNKNOWN_PREVIOUS_FINDING", "上一轮没有未关闭的问题：" + resolution.findingId()));
                continue;
            }
            if (!addressed.add(resolution.findingId())) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "DUPLICATE_FINDING_ID", "同一问题被重复处理：" + resolution.findingId()));
                continue;
            }
            toSave.add(new VersionedFinding(
                    versioned.prdVersion(), versioned.finding().resolve(resolution.resolution(), now)));
        }

        List<PrdReviewResult.Withdrawal> withdrawn = result.withdrawnFindings();
        for (int index = 0; index < withdrawn.size(); index++) {
            PrdReviewResult.Withdrawal withdrawal = withdrawn.get(index);
            String pointer = "$.withdrawnFindings[" + index + "]";
            VersionedFinding versioned = previous.get(withdrawal.findingId());
            if (versioned == null) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "UNKNOWN_PREVIOUS_FINDING", "上一轮没有未关闭的问题：" + withdrawal.findingId()));
                continue;
            }
            if (!addressed.add(withdrawal.findingId())) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "DUPLICATE_FINDING_ID", "同一问题被重复处理：" + withdrawal.findingId()));
                continue;
            }
            toSave.add(new VersionedFinding(
                    versioned.prdVersion(), versioned.finding().withdraw(withdrawal.reason(), now)));
        }

        Set<String> newIds = new HashSet<>();
        List<PrdReviewResult.Finding> findings = result.findings();
        for (int index = 0; index < findings.size(); index++) {
            PrdReviewResult.Finding finding = findings.get(index);
            String pointer = "$.findings[" + index + "]";
            if (!newIds.add(finding.findingId())) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "DUPLICATE_FINDING_ID", "本轮问题编号重复：" + finding.findingId()));
                continue;
            }
            if (previous.containsKey(finding.findingId()) && !addressed.add(finding.findingId())) {
                violations.add(ContractViolation.of(
                        pointer + ".findingId", "DUPLICATE_FINDING_ID", "同一问题被重复处理：" + finding.findingId()));
                continue;
            }
            ReviewFinding.Type type = enumValue(ReviewFinding.Type.class, finding.type(), pointer + ".type", "INVALID_FINDING_TYPE", violations);
            ReviewFinding.Severity severity =
                    enumValue(ReviewFinding.Severity.class, finding.severity(), pointer + ".severity", "INVALID_SEVERITY", violations);
            if (type == null || severity == null) {
                continue;
            }
            for (String requirementId : finding.relatedRequirementIds()) {
                if (!requirementIds.contains(requirementId)) {
                    violations.add(ContractViolation.of(
                            pointer + ".relatedRequirementIds",
                            "UNKNOWN_REQUIREMENT",
                            "问题关联了冻结需求中不存在的编号：" + requirementId));
                }
            }
            if ((severity == ReviewFinding.Severity.BLOCKER || severity == ReviewFinding.Severity.MAJOR)
                    && (finding.prdEvidence() == null || finding.prdEvidence().isBlank())) {
                violations.add(ContractViolation.of(
                        pointer + ".prdEvidence", "EVIDENCE_REQUIRED", severity + " 级别问题必须提供可核对的 PRD 依据"));
                continue;
            }
            ReviewFinding created = ReviewFinding.open(
                    finding.findingId(),
                    type,
                    severity,
                    Set.copyOf(finding.relatedRequirementIds()),
                    finding.prdEvidence(),
                    finding.description(),
                    finding.suggestion(),
                    now);
            toSave.add(new VersionedFinding(prdVersion, created));
            openAfter.add(created);
        }

        previous.forEach((findingId, versioned) -> {
            if (!addressed.contains(findingId)) {
                violations.add(ContractViolation.of(
                        "$.findings",
                        "PREVIOUS_FINDING_UNADDRESSED",
                        "上一轮问题未被关闭、撤回或重新提出：" + findingId));
            }
        });

        if (!violations.isEmpty()) {
            return new Mapped(List.of(), List.of(), List.copyOf(violations));
        }
        return new Mapped(List.copyOf(toSave), List.copyOf(openAfter), List.of());
    }

    private static <E extends Enum<E>> E enumValue(
            Class<E> type, String value, String pointer, String code, List<ContractViolation> violations) {
        try {
            return Enum.valueOf(type, value);
        } catch (IllegalArgumentException | NullPointerException e) {
            violations.add(ContractViolation.of(pointer, code, "取值非法：" + value));
            return null;
        }
    }
}
