package io.throughline.artifact;

import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;

/**
 * 基线变更影响：受影响的需求条目与需要复查的 PRD 章节（技术方案 §7.2）。
 *
 * <p>任何条目变更都要求 PRD 重新校验；{@code sectionsToRevisit} 用于定位需要修订的章节。
 */
public record BaselineChangeImpact(
        ArtifactVersion fromVersion,
        ArtifactVersion toVersion,
        Set<String> impactedRequirementIds,
        Set<String> sectionsToRevisit,
        boolean requiresPrdRevalidation) {

    public BaselineChangeImpact {
        Objects.requireNonNull(fromVersion, "fromVersion");
        Objects.requireNonNull(toVersion, "toVersion");
        impactedRequirementIds = Set.copyOf(Objects.requireNonNull(impactedRequirementIds, "impactedRequirementIds"));
        sectionsToRevisit = Set.copyOf(Objects.requireNonNull(sectionsToRevisit, "sectionsToRevisit"));
    }

    public static BaselineChangeImpact analyze(BaselineChange change, PrdCoverage coverage) {
        Objects.requireNonNull(change, "change");
        Objects.requireNonNull(coverage, "coverage");
        Set<String> impacted = change.changedItemIds();
        Set<String> sections = new TreeSet<>();
        impacted.forEach(itemId -> sections.addAll(coverage.sectionsOf(itemId)));
        return new BaselineChangeImpact(
                change.fromVersion(), change.toVersion(), impacted, sections, !impacted.isEmpty());
    }
}