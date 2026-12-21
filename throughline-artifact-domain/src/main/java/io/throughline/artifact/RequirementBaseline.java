package io.throughline.artifact;

import io.throughline.workflow.FreezeReadiness;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * 需求基线的一个版本：不可变条目集合 + sha256。
 *
 * <p>候选版本由需求分析师起草；冻结版本是 PRD 编写和评审的唯一范围依据（技术方案 §7.2）。
 * 条目变更必须产生新版本，不覆盖旧版本。
 */
public record RequirementBaseline(
        ArtifactVersion version,
        Status status,
        List<RequirementItem> items,
        ContentHash sha256,
        Instant createdAt) {

    public enum Status {
        /** 候选稿，尚未冻结。 */
        CANDIDATE,
        /** 已冻结，可作为 PRD 范围依据。 */
        FROZEN,
        /** 已被新版本取代。 */
        SUPERSEDED
    }

    public RequirementBaseline {
        Objects.requireNonNull(version, "version");
        if (version.type() != ArtifactType.REQUIREMENT_BASELINE) {
            throw new IllegalArgumentException("需求基线必须使用 REQ 版本");
        }
        Objects.requireNonNull(status, "status");
        items = List.copyOf(Objects.requireNonNull(items, "items"));
        long distinctIds = items.stream().map(RequirementItem::itemId).distinct().count();
        if (distinctIds != items.size()) {
            throw new IllegalArgumentException("需求条目编号重复");
        }
        Objects.requireNonNull(sha256, "sha256");
        if (!ContentHash.of(canonicalContent(version, items)).equals(sha256)) {
            throw new IllegalArgumentException("sha256 与内容不一致");
        }
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static RequirementBaseline candidate(ArtifactVersion version, List<RequirementItem> items, Instant now) {
        return new RequirementBaseline(version, Status.CANDIDATE, items, hashOf(version, items), now);
    }

    public static RequirementBaseline frozen(ArtifactVersion version, List<RequirementItem> items, Instant now) {
        RequirementBaseline baseline = candidate(version, items, now);
        return baseline.freeze();
    }

    /** 冻结候选稿；冻结前置条件不满足时拒绝。 */
    public RequirementBaseline freeze() {
        if (status != Status.CANDIDATE) {
            throw new IllegalStateException("只有候选稿可以冻结，当前状态：" + status);
        }
        if (!isFreezable()) {
            throw new IllegalStateException("不满足冻结前置条件：" + String.join("；", freezeReadiness().blockingReasons()));
        }
        return new RequirementBaseline(version, Status.FROZEN, items, sha256, createdAt);
    }

    /** 标记为已被新版本取代。 */
    public RequirementBaseline superseded() {
        if (status != Status.FROZEN) {
            throw new IllegalStateException("只有已冻结的基线可以被取代，当前状态：" + status);
        }
        return new RequirementBaseline(version, Status.SUPERSEDED, items, sha256, createdAt);
    }

    /** 冻结前置条件检查结果（技术方案 §7.2）。 */
    public FreezeReadiness freezeReadiness() {
        int openBlockingQuestions = (int) items.stream().filter(RequirementItem::blocksFreeze).count();
        int requirementsWithoutAcceptance = (int) items.stream()
                .filter(item -> item.isFunctional() && !item.hasAcceptance())
                .count();
        boolean scopeRecorded = items.stream().anyMatch(item -> item.kind() == RequirementItem.Kind.SCOPE);
        boolean nonGoalsRecorded = items.stream().anyMatch(item -> item.kind() == RequirementItem.Kind.NON_GOAL);
        // 每条条目都带来源；此外至少要有一条用户确认内容，否则没有任何内容被用户确认过。
        boolean confirmedAndInferredDistinguishable = items.stream()
                .anyMatch(item -> item.source() == RequirementItem.Source.USER_CONFIRMED);
        return new FreezeReadiness(
                openBlockingQuestions,
                requirementsWithoutAcceptance,
                scopeRecorded,
                nonGoalsRecorded,
                confirmedAndInferredDistinguishable);
    }

    public boolean isFreezable() {
        return freezeReadiness().isReady();
    }

    public Optional<RequirementItem> item(String itemId) {
        return items.stream().filter(item -> item.itemId().equals(itemId)).findFirst();
    }

    public List<RequirementItem> confirmedItems() {
        return items.stream()
                .filter(item -> item.source() == RequirementItem.Source.USER_CONFIRMED)
                .collect(Collectors.toList());
    }

    public List<RequirementItem> openItems() {
        return items.stream().filter(RequirementItem::isOpen).collect(Collectors.toList());
    }

    /** 用于计算 sha256 的规范化内容：与条目顺序无关，与状态和时间无关。 */
    public String canonicalContent() {
        return canonicalContent(version, items);
    }

    private static ContentHash hashOf(ArtifactVersion version, List<RequirementItem> items) {
        return ContentHash.of(canonicalContent(version, items));
    }

    private static String canonicalContent(ArtifactVersion version, List<RequirementItem> items) {
        StringBuilder builder = new StringBuilder(version.toString()).append('\n');
        items.stream()
                .sorted(Comparator.comparing(RequirementItem::itemId))
                .forEach(item -> builder
                        .append(item.itemId()).append('|')
                        .append(item.kind()).append('|')
                        .append(item.source()).append('|')
                        .append(item.openQuestion()).append('|')
                        .append(item.blocksFreeze()).append('|')
                        .append(item.statement()).append('|')
                        .append(acceptanceText(item.acceptance()))
                        .append('\n'));
        return builder.toString();
    }

    private static String acceptanceText(RequirementItem.AcceptanceCriterion acceptance) {
        if (acceptance == null) {
            return "";
        }
        return acceptance.description() + "|" + acceptance.verifiable() + "|" + acceptance.toBeRefined();
    }
}