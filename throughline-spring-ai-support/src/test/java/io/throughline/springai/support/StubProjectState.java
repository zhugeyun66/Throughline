package io.throughline.springai.support;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.ProjectBrief;
import io.throughline.application.context.VersionedFinding;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.WorkflowInstance;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 只读项目状态替身：工具测试只填充所需数据，并记录读取次数。 */
public final class StubProjectState implements ProjectStatePort {

    public final List<RequirementBaseline> baselines = new ArrayList<>();
    public final Map<ArtifactType, List<ArtifactRevision>> revisions = new LinkedHashMap<>();
    public final Map<String, PrdCoverage> coverage = new LinkedHashMap<>();
    public final Map<ArtifactVersion, List<ReviewFinding>> findings = new LinkedHashMap<>();
    public final List<Decision> decisions = new ArrayList<>();
    public int workflowLookups;
    public int projectBriefLookups;

    @Override
    public Optional<WorkflowInstance> workflow(UUID workflowId) {
        workflowLookups++;
        return Optional.empty();
    }

    @Override
    public Optional<ProjectBrief> brief(String projectId) {
        projectBriefLookups++;
        return Optional.empty();
    }

    @Override
    public List<RequirementBaseline> baselines(String projectId) {
        return List.copyOf(baselines);
    }

    @Override
    public Optional<ArtifactRevision> latestRevision(String projectId, ArtifactType type) {
        List<ArtifactRevision> list = revisions(projectId, type);
        return list.isEmpty() ? Optional.empty() : Optional.of(list.get(list.size() - 1));
    }

    @Override
    public List<ArtifactRevision> revisions(String projectId, ArtifactType type) {
        return List.copyOf(revisions.getOrDefault(type, List.of()));
    }

    @Override
    public Optional<PrdCoverage> coverage(String projectId, ArtifactVersion prdVersion) {
        return Optional.ofNullable(coverage.get(prdVersion.toString()));
    }

    @Override
    public List<VersionedFinding> openFindings(String projectId) {
        List<VersionedFinding> open = new ArrayList<>();
        findings.forEach((version, list) -> list.stream()
                .filter(ReviewFinding::isOpen)
                .forEach(finding -> open.add(new VersionedFinding(version, finding))));
        return List.copyOf(open);
    }

    @Override
    public List<ReviewFinding> findings(String projectId, ArtifactVersion prdVersion) {
        return List.copyOf(findings.getOrDefault(prdVersion, List.of()));
    }

    @Override
    public List<ExpertConsultation> consultations(String projectId) {
        return List.of();
    }

    @Override
    public List<Decision> decisions(String projectId) {
        return List.copyOf(decisions);
    }

    @Override
    public List<ClarificationExchange> clarificationExchanges(String projectId) {
        return List.of();
    }
}
