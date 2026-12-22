package io.throughline.persistence.port;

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
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.artifact.ClarificationExchangeRepository;
import io.throughline.persistence.artifact.DecisionRepository;
import io.throughline.persistence.artifact.ExpertConsultationRepository;
import io.throughline.persistence.artifact.PrdCoverageRepository;
import io.throughline.persistence.artifact.ProjectBriefRepository;
import io.throughline.persistence.artifact.RequirementBaselineRepository;
import io.throughline.persistence.artifact.ReviewFindingRepository;
import io.throughline.persistence.workflow.WorkflowInstanceRepository;
import io.throughline.workflow.WorkflowInstance;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用层只读状态端口的持久化实现。
 */
@Component
public class ProjectStateAdapter implements ProjectStatePort {

    private final WorkflowInstanceRepository workflowRepository;
    private final ProjectBriefRepository briefRepository;
    private final RequirementBaselineRepository baselineRepository;
    private final ArtifactRepository artifactRepository;
    private final PrdCoverageRepository coverageRepository;
    private final ReviewFindingRepository findingRepository;
    private final ExpertConsultationRepository consultationRepository;
    private final DecisionRepository decisionRepository;
    private final ClarificationExchangeRepository exchangeRepository;

    public ProjectStateAdapter(
            WorkflowInstanceRepository workflowRepository,
            ProjectBriefRepository briefRepository,
            RequirementBaselineRepository baselineRepository,
            ArtifactRepository artifactRepository,
            PrdCoverageRepository coverageRepository,
            ReviewFindingRepository findingRepository,
            ExpertConsultationRepository consultationRepository,
            DecisionRepository decisionRepository,
            ClarificationExchangeRepository exchangeRepository) {
        this.workflowRepository = workflowRepository;
        this.briefRepository = briefRepository;
        this.baselineRepository = baselineRepository;
        this.artifactRepository = artifactRepository;
        this.coverageRepository = coverageRepository;
        this.findingRepository = findingRepository;
        this.consultationRepository = consultationRepository;
        this.decisionRepository = decisionRepository;
        this.exchangeRepository = exchangeRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<WorkflowInstance> workflow(UUID workflowId) {
        return workflowRepository.findById(workflowId);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProjectBrief> brief(String projectId) {
        return briefRepository.find(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<RequirementBaseline> baselines(String projectId) {
        List<RequirementBaseline> baselines = new ArrayList<>();
        for (ArtifactVersion version : baselineRepository.findVersions(projectId)) {
            baselineRepository.find(projectId, version).ifPresent(baselines::add);
        }
        return List.copyOf(baselines);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ArtifactRevision> latestRevision(String projectId, ArtifactType type) {
        List<ArtifactRevision> revisions = artifactRepository.findRevisions(projectId, type);
        return revisions.isEmpty() ? Optional.empty() : Optional.of(revisions.get(revisions.size() - 1));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ArtifactRevision> revisions(String projectId, ArtifactType type) {
        return artifactRepository.findRevisions(projectId, type);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PrdCoverage> coverage(String projectId, ArtifactVersion prdVersion) {
        return coverageRepository.find(projectId, prdVersion);
    }

    @Override
    @Transactional(readOnly = true)
    public List<VersionedFinding> openFindings(String projectId) {
        return findingRepository.findLatestOpen(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReviewFinding> findings(String projectId, ArtifactVersion prdVersion) {
        return findingRepository.findByPrdVersion(projectId, prdVersion);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ExpertConsultation> consultations(String projectId) {
        return consultationRepository.findByProject(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Decision> decisions(String projectId) {
        return decisionRepository.findAll(projectId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClarificationExchange> clarificationExchanges(String projectId) {
        return exchangeRepository.findByProject(projectId);
    }
}
