package io.throughline.web.api.query;

import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.WorkflowEventStream;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.Decision;
import io.throughline.web.api.dto.WorkflowResponses;
import io.throughline.web.api.error.WorkflowNotFoundException;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 查询用例：当前状态、产物版本、评审问题、待决策事项与事件补取（技术方案 §14.1、§14.2）。
 */
@Service
public class WorkflowQueryService {

    private final ProjectStatePort state;
    private final WorkflowEventStream events;

    public WorkflowQueryService(ProjectStatePort state, WorkflowEventStream events) {
        this.state = state;
        this.events = events;
    }

    /** 工作流概览。 */
    public WorkflowResponses.WorkflowSummary summary(UUID workflowId) {
        WorkflowInstance instance = require(workflowId);
        Map<String, Integer> counters = new LinkedHashMap<>();
        counters.put("autoRevisionRounds", instance.autoRevisionRounds());
        counters.put("autoConsultations", instance.autoConsultations());
        counters.put("onDemandConsultations", instance.onDemandConsultations());
        counters.put("draftFixAttempts", instance.draftFixAttempts());
        counters.put("revisionFixAttempts", instance.revisionFixAttempts());
        counters.put("automaticFailureRetries", instance.automaticFailureRetries());
        return new WorkflowResponses.WorkflowSummary(
                instance.id(),
                instance.projectId(),
                instance.state().name(),
                instance.state().isWaitingForUser(),
                instance.state().isFailed(),
                instance.version(),
                instance.templateVersion(),
                instance.boundBaselineVersion(),
                instance.exportedPrdVersion(),
                instance.failureCode(),
                counters,
                events.latestSequence(workflowId));
    }

    /** 指定类型产物的修订与最新内容。 */
    public WorkflowResponses.Artifact artifact(UUID workflowId, ArtifactType type) {
        WorkflowInstance instance = require(workflowId);
        List<ArtifactRevision> revisions = state.revisions(instance.projectId(), type);
        List<WorkflowResponses.Revision> summaries = revisions.stream()
                .map(revision -> new WorkflowResponses.Revision(
                        revision.version().toString(),
                        revision.sha256().hex(),
                        revision.author().name(),
                        revision.changeReason(),
                        revision.inputVersions(),
                        revision.createdAt()))
                .toList();
        String latestContent = revisions.isEmpty() ? null : revisions.get(revisions.size() - 1).content();
        return new WorkflowResponses.Artifact(type.name(), summaries, latestContent);
    }

    /** 仍未关闭的评审问题。 */
    public List<WorkflowResponses.Finding> openFindings(UUID workflowId) {
        WorkflowInstance instance = require(workflowId);
        return state.openFindings(instance.projectId()).stream()
                .map(versioned -> new WorkflowResponses.Finding(
                        versioned.finding().findingId(),
                        versioned.prdVersion().toString(),
                        versioned.finding().type().name(),
                        versioned.finding().severity().name(),
                        versioned.finding().status().name(),
                        versioned.finding().description(),
                        versioned.finding().prdEvidence(),
                        versioned.finding().suggestion(),
                        versioned.finding().relatedRequirementIds()))
                .toList();
    }

    /** 全部用户决策。 */
    public List<WorkflowResponses.Decision> decisions(UUID workflowId) {
        WorkflowInstance instance = require(workflowId);
        return state.decisions(instance.projectId()).stream()
                .map(WorkflowQueryService::toDecision)
                .toList();
    }

    /** 按序号补取事件。 */
    public List<WorkflowResponses.Event> events(UUID workflowId, long afterSequence) {
        require(workflowId);
        return events.findAfter(workflowId, afterSequence).stream()
                .map(WorkflowQueryService::toEvent)
                .toList();
    }

    /** 事件 DTO 映射。 */
    public static WorkflowResponses.Event toEvent(WorkflowEvent event) {
        return new WorkflowResponses.Event(
                event.sequence(),
                event.type().name(),
                event.fromState() == null ? null : event.fromState().name(),
                event.toState().name(),
                event.command() == null ? null : event.command().name(),
                event.actor().name(),
                event.idempotencyKey(),
                event.reason(),
                event.manualOverrideCode(),
                event.versionAfter(),
                event.occurredAt());
    }

    private static WorkflowResponses.Decision toDecision(Decision decision) {
        return new WorkflowResponses.Decision(
                decision.decisionId(),
                decision.type().name(),
                decision.summary(),
                decision.rationale(),
                decision.status().name(),
                decision.relatedRequirementIds(),
                decision.relatedConsultationId());
    }

    private WorkflowInstance require(UUID workflowId) {
        return state.workflow(workflowId).orElseThrow(() -> new WorkflowNotFoundException(workflowId));
    }
}
