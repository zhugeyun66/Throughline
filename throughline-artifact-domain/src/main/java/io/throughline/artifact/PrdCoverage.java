package io.throughline.artifact;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * PRD 的需求覆盖关系：每条需求条目对应哪些 PRD 章节（技术方案 §5.3、§7.6）。
 *
 * <p>用于从需求到 PRD 的覆盖检查，以及基线变更时定位受影响的 PRD 章节。
 */
public record PrdCoverage(ArtifactVersion prdVersion, Map<String, Set<String>> sectionsByRequirement) {

    public PrdCoverage {
        Objects.requireNonNull(prdVersion, "prdVersion");
        if (prdVersion.type() != ArtifactType.PRD) {
            throw new IllegalArgumentException("覆盖关系必须引用 PRD 版本");
        }
        Objects.requireNonNull(sectionsByRequirement, "sectionsByRequirement");
        Map<String, Set<String>> copy = new LinkedHashMap<>();
        sectionsByRequirement.forEach((requirementId, sections) -> {
            Texts.requireText(requirementId, "需求条目编号");
            Objects.requireNonNull(sections, "章节集合");
            sections.forEach(section -> Texts.requireText(section, "章节键"));
            copy.put(requirementId, Set.copyOf(sections));
        });
        sectionsByRequirement = Map.copyOf(copy);
    }

    public static PrdCoverage empty(ArtifactVersion prdVersion) {
        return new PrdCoverage(prdVersion, Map.of());
    }

    public Set<String> sectionsOf(String requirementItemId) {
        return sectionsByRequirement.getOrDefault(requirementItemId, Set.of());
    }

    public boolean covers(String requirementItemId) {
        return !sectionsOf(requirementItemId).isEmpty();
    }

    public Set<String> coveredRequirementIds() {
        return sectionsByRequirement.keySet();
    }
}