package io.throughline.artifact;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * 基线变更：从一个冻结基线到新基线的条目差异与变更原因（技术方案 §7.2）。
 *
 * <p>接受新增范围时不直接改旧基线，而是生成新基线版本，并计算受影响的需求与 PRD 章节。
 */
public record BaselineChange(
        ArtifactVersion fromVersion,
        ArtifactVersion toVersion,
        List<RequirementItemChange> itemChanges,
        String reason,
        Instant createdAt) {

    public enum ChangeType {
        ADDED,
        MODIFIED,
        REMOVED
    }

    /**
     * 单条条目的变更。
     *
     * @param type   变更类型
     * @param itemId 条目编号
     * @param before 变更前条目，新增时为空
     * @param after  变更后条目，删除时为空
     */
    public record RequirementItemChange(
            ChangeType type, String itemId, RequirementItem before, RequirementItem after) {

        public RequirementItemChange {
            Objects.requireNonNull(type, "type");
            Texts.requireText(itemId, "itemId");
            if (type == ChangeType.ADDED && after == null) {
                throw new IllegalArgumentException("新增条目必须提供变更后内容");
            }
            if (type == ChangeType.REMOVED && before == null) {
                throw new IllegalArgumentException("删除条目必须提供变更前内容");
            }
            if (type == ChangeType.MODIFIED && (before == null || after == null)) {
                throw new IllegalArgumentException("修改条目必须同时提供变更前后内容");
            }
        }
    }

    public BaselineChange {
        Objects.requireNonNull(fromVersion, "fromVersion");
        Objects.requireNonNull(toVersion, "toVersion");
        if (!toVersion.isAfter(fromVersion)) {
            throw new IllegalArgumentException("新基线版本必须高于原基线版本");
        }
        itemChanges = List.copyOf(Objects.requireNonNull(itemChanges, "itemChanges"));
        Texts.requireText(reason, "reason");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** 计算两个基线版本之间的差异。 */
    public static BaselineChange between(RequirementBaseline from, RequirementBaseline to, String reason, Instant now) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Map<String, RequirementItem> before = index(from);
        Map<String, RequirementItem> after = index(to);
        List<RequirementItemChange> changes = new ArrayList<>();
        Set<String> allIds = new TreeSet<>(before.keySet());
        allIds.addAll(after.keySet());
        for (String itemId : allIds) {
            RequirementItem oldItem = before.get(itemId);
            RequirementItem newItem = after.get(itemId);
            if (oldItem == null) {
                changes.add(new RequirementItemChange(ChangeType.ADDED, itemId, null, newItem));
            } else if (newItem == null) {
                changes.add(new RequirementItemChange(ChangeType.REMOVED, itemId, oldItem, null));
            } else if (!oldItem.equals(newItem)) {
                changes.add(new RequirementItemChange(ChangeType.MODIFIED, itemId, oldItem, newItem));
            }
        }
        return new BaselineChange(from.version(), to.version(), changes, reason, now);
    }

    public Set<String> changedItemIds() {
        return itemChanges.stream()
                .map(RequirementItemChange::itemId)
                .collect(Collectors.toCollection(TreeSet::new));
    }

    public boolean isEmpty() {
        return itemChanges.isEmpty();
    }

    private static Map<String, RequirementItem> index(RequirementBaseline baseline) {
        Map<String, RequirementItem> map = new LinkedHashMap<>();
        baseline.items().forEach(item -> map.put(item.itemId(), item));
        return map;
    }
}