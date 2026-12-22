package io.throughline.application;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.ProjectBrief;
import io.throughline.application.context.VersionedFinding;
import io.throughline.application.port.ArtifactRevisionDraft;
import io.throughline.application.port.OutboxTaskRequest;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommit;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.port.WorkflowStart;
import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowPolicy;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 内存版状态与提交端口：用于不依赖数据库的闭环测试。
 *
 * <p>语义与持久化适配器保持一致：命令重放不产生事件时不写入任何数据；
 * 评审问题按 {@code PRD 版本 + 问题编号} 覆盖更新；未关闭问题按问题编号取最近更新的一条。
 */
final class InMemoryThroughline implements ProjectStatePort, StepCommitPort {

    private final Map<UUID, WorkflowInstance> workflows = new LinkedHashMap<>();
    private final Map<String, ProjectBrief> briefs = new LinkedHashMap<>();
    private final Map<String, List<RequirementBaseline>> baselines = new LinkedHashMap<>();
    private final Map<String, Map<ArtifactType, List<ArtifactRevision>>> artifacts = new LinkedHashMap<>();
    private final Map<String, Map<String, PrdCoverage>> coverages = new LinkedHashMap<>();
    private final List<VersionedFinding> findings = new ArrayList<>();
    private final List<ExpertConsultation> consultations = new ArrayList<>();
    private final List<Decision> decisions = new ArrayList<>();
    private final List<ClarificationExchange> exchanges = new ArrayList<>();
    private final List<AgentRun> agentRuns = new ArrayList<>();
    private final List<WorkflowEvent> events = new ArrayList<>();
    private final Deque<AgentTaskPayload> outbox = new ArrayDeque<>();

    @Override
    public Optional<WorkflowInstance> workflow(UUID workflowId) {
        return Optional.ofNullable(workflows.get(workflowId));
    }

    @Override
    public Optional<ProjectBrief> brief(String projectId) {
        return Optional.ofNullable(briefs.get(projectId));
    }

    @Override
    public List<RequirementBaseline> baselines(String projectId) {
        return List.copyOf(baselines.getOrDefault(projectId, List.of()));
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
        return Optional.ofNullable(coverages.getOrDefault(projectId, Map.of()).get(prdVersion.toString()));
    }

    @Override
    public List<VersionedFinding> openFindings(String projectId) {
        Map<String, VersionedFinding> latest = new LinkedHashMap<>();
        for (VersionedFinding versioned : findings) {
            VersionedFinding current = latest.get(versioned.finding().findingId());
            if (current == null || !current.finding().updatedAt().isAfter(versioned.finding().updatedAt())) {
                latest.put(versioned.finding().findingId(), versioned);
            }
        }
        return latest.values().stream().filter(versioned -> versioned.finding().isOpen()).toList();
    }

    @Override
    public List<ReviewFinding> findings(String projectId, ArtifactVersion prdVersion) {
        return findings.stream()
                .filter(versioned -> versioned.prdVersion().equals(prdVersion))
                .map(VersionedFinding::finding)
                .toList();
    }

    @Override
    public List<ExpertConsultation> consultations(String projectId) {
        return List.copyOf(consultations);
    }

    @Override
    public List<Decision> decisions(String projectId) {
        return List.copyOf(decisions);
    }

    @Override
    public List<ClarificationExchange> clarificationExchanges(String projectId) {
        return List.copyOf(exchanges);
    }

    @Override
    public List<WorkflowEvent> start(WorkflowStart start) {
        WorkflowInstance instance = WorkflowInstance.start(
                start.projectId(), start.templateVersion(), start.actor(), start.idempotencyKey(), start.now());
        workflows.put(instance.id(), instance);
        briefs.put(start.projectId(), start.brief());
        List<WorkflowEvent> created = instance.drainEvents();
        events.addAll(created);
        enqueue(start.outboxTasks());
        return created;
    }

    @Override
    public List<WorkflowEvent> commit(StepCommit commit, WorkflowPolicy policy) {
        List<WorkflowEvent> committed = List.of();
        if (commit.command() != null) {
            WorkflowInstance instance = workflows.get(commit.workflowId());
            instance.apply(commit.command(), policy);
            committed = instance.drainEvents();
            if (committed.isEmpty()) {
                return committed;
            }
            events.addAll(committed);
        }
        write(commit);
        enqueue(commit.outboxTasks());
        return committed;
    }

    /** 依次执行队列中的后台任务，直到队列清空。 */
    void drain(AgentTaskExecutor executor) {
        int guard = 0;
        while (!outbox.isEmpty()) {
            if (guard++ > 200) {
                throw new IllegalStateException("后台任务未收敛，可能存在死循环");
            }
            executor.execute(outbox.poll());
        }
    }

    /** 重新投递队列中的全部任务（模拟重复投递）。 */
    void redeliver(AgentTaskExecutor executor) {
        List<AgentTaskPayload> pending = List.copyOf(outbox);
        outbox.clear();
        pending.forEach(payload -> outbox.add(payload.withDeliveryAttempt(payload.deliveryAttempt() + 1)));
        drain(executor);
    }

    List<AgentRun> agentRuns() {
        return List.copyOf(agentRuns);
    }

    List<WorkflowEvent> events() {
        return List.copyOf(events);
    }

    int pendingTasks() {
        return outbox.size();
    }

    private void write(StepCommit commit) {
        String projectId = commit.projectId();
        if (commit.brief() != null) {
            briefs.put(projectId, commit.brief());
        }
        for (ArtifactRevisionDraft draft : commit.artifactRevisions()) {
            Map<ArtifactType, List<ArtifactRevision>> byType =
                    artifacts.computeIfAbsent(draft.projectId(), key -> new LinkedHashMap<>());
            List<ArtifactRevision> revisions = byType.computeIfAbsent(draft.type(), key -> new ArrayList<>());
            boolean exists = revisions.stream().anyMatch(revision -> revision.version().equals(draft.version()));
            if (!exists) {
                revisions.add(ArtifactRevision.create(
                        draft.type(),
                        draft.version(),
                        draft.content(),
                        draft.inputVersions(),
                        draft.author(),
                        draft.changeReason(),
                        draft.now()));
            }
        }
        for (RequirementBaseline baseline : commit.baselines()) {
            List<RequirementBaseline> list = baselines.computeIfAbsent(projectId, key -> new ArrayList<>());
            list.removeIf(existing -> existing.version().equals(baseline.version()));
            list.add(baseline);
        }
        for (PrdCoverage coverage : commit.coverages()) {
            coverages.computeIfAbsent(projectId, key -> new LinkedHashMap<>())
                    .put(coverage.prdVersion().toString(), coverage);
        }
        for (VersionedFinding versioned : commit.findings()) {
            findings.removeIf(existing -> existing.prdVersion().equals(versioned.prdVersion())
                    && existing.finding().findingId().equals(versioned.finding().findingId()));
            findings.add(versioned);
        }
        for (ExpertConsultation consultation : commit.consultations()) {
            consultations.removeIf(existing -> existing.consultationId().equals(consultation.consultationId()));
            consultations.add(consultation);
        }
        for (Decision decision : commit.decisions()) {
            decisions.removeIf(existing -> existing.decisionId().equals(decision.decisionId()));
            decisions.add(decision);
        }
        for (ClarificationExchange exchange : commit.clarificationExchanges()) {
            exchanges.removeIf(existing -> existing.exchangeId().equals(exchange.exchangeId()));
            exchanges.add(exchange);
        }
        agentRuns.addAll(commit.agentRuns());
    }

    private void enqueue(List<OutboxTaskRequest> requests) {
        for (OutboxTaskRequest request : requests) {
            outbox.add(AgentTaskPayload.fromJson(request.payload()));
        }
    }
}
