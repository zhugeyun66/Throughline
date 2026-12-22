package io.throughline.agentscope.adapter;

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

/**
 * 只读状态端口的测试替身：只提供会话编排需要的最小视图。
 */
final class StubProjectState implements ProjectStatePort {

    private final Map<UUID, WorkflowInstance> workflows = new LinkedHashMap<>();
    private final Map<String, Map<ArtifactType, List<ArtifactRevision>>> artifacts = new LinkedHashMap<>();

    void addWorkflow(WorkflowInstance instance) {
        workflows.put(instance.id(), instance);
    }

    void addRevision(String projectId, ArtifactRevision revision) {
        artifacts.computeIfAbsent(projectId, key -> new LinkedHashMap<>())
                .computeIfAbsent(revision.type(), key -> new ArrayList<>())
                .add(revision);
    }

    @Override
    public Optional<WorkflowInstance> workflow(UUID workflowId) {
        return Optional.ofNullable(workflows.get(workflowId));
    }

    @Override
    public Optional<ProjectBrief> brief(String projectId) {
        return Optional.empty();
    }

    @Override
    public List<RequirementBaseline> baselines(String projectId) {
        return List.of();
    }

    @Override
    public Optional<ArtifactRevision> latestRevision(String projectId, ArtifactType type) {
        List<ArtifactRevision> revisions = artifacts.getOrDefault(projectId, Map.of()).getOrDefault(type, List.of());
        return revisions.isEmpty() ? Optional.empty() : Optional.of(revisions.get(revisions.size() - 1));
    }

    @Override
    public List<ArtifactRevision> revisions(String projectId, ArtifactType type) {
        return List.copyOf(artifacts.getOrDefault(projectId, Map.of()).getOrDefault(type, List.of()));
    }

    @Override
    public Optional<PrdCoverage> coverage(String projectId, ArtifactVersion prdVersion) {
        return Optional.empty();
    }

    @Override
    public List<VersionedFinding> openFindings(String projectId) {
        return List.of();
    }

    @Override
    public List<ReviewFinding> findings(String projectId, ArtifactVersion prdVersion) {
        return List.of();
    }

    @Override
    public List<ExpertConsultation> consultations(String projectId) {
        return List.of();
    }

    @Override
    public List<Decision> decisions(String projectId) {
        return List.of();
    }

    @Override
    public List<ClarificationExchange> clarificationExchanges(String projectId) {
        return List.of();
    }
}
