package io.throughline.persistence.port;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.VersionedFinding;
import io.throughline.application.port.ArtifactRevisionDraft;
import io.throughline.application.port.OutboxTaskRequest;
import io.throughline.application.port.StepCommit;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.port.WorkflowStart;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.persistence.artifact.AgentRunRepository;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.artifact.ClarificationExchangeRepository;
import io.throughline.persistence.artifact.DecisionRepository;
import io.throughline.persistence.artifact.ExpertConsultationRepository;
import io.throughline.persistence.artifact.PrdCoverageRepository;
import io.throughline.persistence.artifact.ProjectBriefRepository;
import io.throughline.persistence.artifact.RequirementBaselineRepository;
import io.throughline.persistence.artifact.ReviewFindingRepository;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.workflow.ArtifactWrite;
import io.throughline.persistence.workflow.OutboxRequest;
import io.throughline.persistence.workflow.WorkflowCommitService;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowPolicy;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 应用层步骤提交端口的持久化实现（技术方案 §12）。
 *
 * <p>状态迁移、领域事件与待执行任务由 {@link WorkflowCommitService} 在同一事务内提交，
 * 产物修订与门禁相关聚合随后在同一事务内写入；任何一步失败整体回滚。
 *
 * <p>幂等：命令重放（相同幂等键）不会产生事件，此时跳过全部写入，避免重复产物与重复任务。
 */
@Component
public class StepCommitAdapter implements StepCommitPort {

    private final WorkflowCommitService commitService;
    private final OutboxRepository outboxRepository;
    private final ArtifactRepository artifactRepository;
    private final RequirementBaselineRepository baselineRepository;
    private final PrdCoverageRepository coverageRepository;
    private final ReviewFindingRepository findingRepository;
    private final ExpertConsultationRepository consultationRepository;
    private final DecisionRepository decisionRepository;
    private final ClarificationExchangeRepository exchangeRepository;
    private final AgentRunRepository agentRunRepository;
    private final ProjectBriefRepository briefRepository;

    public StepCommitAdapter(
            WorkflowCommitService commitService,
            OutboxRepository outboxRepository,
            ArtifactRepository artifactRepository,
            RequirementBaselineRepository baselineRepository,
            PrdCoverageRepository coverageRepository,
            ReviewFindingRepository findingRepository,
            ExpertConsultationRepository consultationRepository,
            DecisionRepository decisionRepository,
            ClarificationExchangeRepository exchangeRepository,
            AgentRunRepository agentRunRepository,
            ProjectBriefRepository briefRepository) {
        this.commitService = commitService;
        this.outboxRepository = outboxRepository;
        this.artifactRepository = artifactRepository;
        this.baselineRepository = baselineRepository;
        this.coverageRepository = coverageRepository;
        this.findingRepository = findingRepository;
        this.consultationRepository = consultationRepository;
        this.decisionRepository = decisionRepository;
        this.exchangeRepository = exchangeRepository;
        this.agentRunRepository = agentRunRepository;
        this.briefRepository = briefRepository;
    }

    @Override
    @Transactional
    public List<WorkflowEvent> start(WorkflowStart start) {
        List<WorkflowEvent> events = commitService.create(
                start.projectId(),
                start.templateVersion(),
                start.actor(),
                start.idempotencyKey(),
                start.now(),
                toOutboxRequests(start.outboxTasks()));
        briefRepository.save(start.projectId(), start.brief());
        return events;
    }

    @Override
    @Transactional
    public List<WorkflowEvent> commit(StepCommit commit, WorkflowPolicy policy) {
        List<WorkflowEvent> events = List.of();
        if (commit.command() != null) {
            events = commitService.commit(
                    commit.workflowId(), commit.command(), policy, toOutboxRequests(commit.outboxTasks()), null);
            if (events.isEmpty()) {
                return events;
            }
        } else {
            // 只落数据、不推进状态时没有迁移事务可依附，待执行任务直接写入 Outbox。
            outboxRepository.appendAll(toOutboxRequests(commit.outboxTasks()));
        }
        writeAggregates(commit);
        return events;
    }

    private void writeAggregates(StepCommit commit) {
        String projectId = commit.projectId();
        if (commit.brief() != null) {
            briefRepository.save(projectId, commit.brief());
        }
        for (ArtifactRevisionDraft draft : commit.artifactRevisions()) {
            artifactRepository.appendIfAbsent(new ArtifactWrite(
                    draft.projectId(),
                    draft.type(),
                    draft.version(),
                    draft.content(),
                    draft.inputVersions(),
                    draft.author(),
                    draft.changeReason(),
                    draft.now()));
        }
        for (RequirementBaseline baseline : commit.baselines()) {
            baselineRepository.save(projectId, baseline);
        }
        for (PrdCoverage coverage : commit.coverages()) {
            coverageRepository.save(projectId, coverage);
        }
        for (VersionedFinding versioned : commit.findings()) {
            findingRepository.save(projectId, versioned.prdVersion(), versioned.finding());
        }
        for (ExpertConsultation consultation : commit.consultations()) {
            consultationRepository.save(projectId, consultation);
        }
        for (Decision decision : commit.decisions()) {
            decisionRepository.save(projectId, decision);
        }
        for (ClarificationExchange exchange : commit.clarificationExchanges()) {
            exchangeRepository.save(projectId, exchange);
        }
        for (AgentRun run : commit.agentRuns()) {
            agentRunRepository.save(projectId, run);
        }
    }

    private static List<OutboxRequest> toOutboxRequests(List<OutboxTaskRequest> requests) {
        List<OutboxRequest> converted = new ArrayList<>();
        for (OutboxTaskRequest request : requests) {
            converted.add(new OutboxRequest(
                    request.aggregateType(),
                    request.aggregateId(),
                    request.eventType(),
                    request.payload(),
                    request.idempotencyKey(),
                    request.now()));
        }
        return converted;
    }
}
