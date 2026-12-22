package io.throughline.web.api.query;

import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.WorkflowEventStream;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ReviewFinding;
import io.throughline.web.api.dto.WorkflowResponses;
import io.throughline.web.api.error.ResourceNotFoundException;
import io.throughline.web.api.error.WorkflowNotFoundException;
import io.throughline.workflow.WorkflowEvent;
import io.throughline.workflow.WorkflowInstance;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/**
 * 查询用例：当前状态、产物版本、评审问题、待决策事项、澄清问答与事件补取（技术方案 §14.1、§14.2）。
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

    /** 指定类型产物的修订与最新内容（兼容旧调用）。 */
    public WorkflowResponses.Artifact artifact(UUID workflowId, ArtifactType type) {
        return artifact(workflowId, type, null);
    }

    /**
     * 指定类型产物的修订与选定版本内容。
     *
     * @param version 可选版本；为空时返回最新修订内容
     */
    public WorkflowResponses.Artifact artifact(UUID workflowId, ArtifactType type, String version) {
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
        ArtifactRevision selected;
        if (version == null || version.isBlank()) {
            selected = revisions.isEmpty() ? null : revisions.get(revisions.size() - 1);
        } else {
            ArtifactVersion parsed = ArtifactVersion.parse(version);
            if (parsed.type() != type) {
                throw new IllegalArgumentException("版本 " + version + " 不属于产物类型 " + type);
            }
            selected = revisions.stream()
                    .filter(revision -> revision.version().equals(parsed))
                    .findFirst()
                    .orElseThrow(() -> new ResourceNotFoundException("产物修订不存在：" + version));
        }
        String content = selected == null ? null : selected.content();
        return new WorkflowResponses.Artifact(type.name(), summaries, content);
    }

    /** 仍未关闭的评审问题。 */
    public List<WorkflowResponses.Finding> openFindings(UUID workflowId) {
        return findings(workflowId, false);
    }

    /**
     * 评审问题。
     *
     * @param includeClosed 为 true 时按 PRD 版本返回全部历史评审问题（用于评审对照）
     */
    public List<WorkflowResponses.Finding> findings(UUID workflowId, boolean includeClosed) {
        WorkflowInstance instance = require(workflowId);
        String projectId = instance.projectId();
        if (!includeClosed) {
            return state.openFindings(projectId).stream()
                    .map(versioned -> toFinding(versioned.prdVersion().toString(), versioned.finding()))
                    .toList();
        }
        Map<ArtifactVersion, List<ReviewFinding>> byVersion = new LinkedHashMap<>();
        for (ArtifactRevision revision : state.revisions(projectId, ArtifactType.PRD)) {
            byVersion.computeIfAbsent(revision.version(), prdVersion -> state.findings(projectId, prdVersion));
        }
        List<WorkflowResponses.Finding> findings = new ArrayList<>();
        for (Map.Entry<ArtifactVersion, List<ReviewFinding>> entry : byVersion.entrySet()) {
            for (ReviewFinding finding : entry.getValue()) {
                findings.add(toFinding(entry.getKey().toString(), finding));
            }
        }
        return List.copyOf(findings);
    }

    /** 澄清问答（含已回答与未回答），供中栏对话与右栏收件箱使用。 */
    public List<WorkflowResponses.Clarification> clarifications(UUID workflowId) {
        WorkflowInstance instance = require(workflowId);
        return state.clarificationExchanges(instance.projectId()).stream()
                .map(exchange -> new WorkflowResponses.Clarification(
                        exchange.exchangeId(),
                        exchange.questionId(),
                        exchange.question(),
                        exchange.reason(),
                        exchange.options(),
                        exchange.impact(),
                        exchange.recommendation(),
                        exchange.allowsUndecided(),
                        exchange.answer(),
                        exchange.answeredBy(),
                        exchange.askedAt(),
                        exchange.answeredAt(),
                        exchange.isAnswered()))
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

    private static WorkflowResponses.Finding toFinding(String prdVersion, ReviewFinding finding) {
        return new WorkflowResponses.Finding(
                finding.findingId(),
                prdVersion,
                finding.type().name(),
                finding.severity().name(),
                finding.status().name(),
                finding.description(),
                finding.prdEvidence(),
                finding.suggestion(),
                finding.resolution(),
                finding.relatedRequirementIds());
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
