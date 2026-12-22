package io.throughline.agentscope.adapter;

import io.throughline.agentcontext.AgentSession;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentcontext.EntryType;
import io.throughline.agentcontext.SessionRequest;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.workflow.WorkflowInstance;
import java.time.Clock;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * 会话感知的任务执行器：给 M5 的步骤执行器套上会话生命周期（技术方案 §9.4、§12）。
 *
 * <p>流程：按复用规则创建或恢复会话 → 记录运行开始 → 委托执行 →
 * 成功时把本轮上下文与正式产物版本绑定并落检查点；失败时把本轮孤立轮次作废。
 * 上下文永远不领先于正式产物。
 *
 * <p>同一任务重复投递时：追加与检查点都按幂等键去重，状态守卫保证不会重复推进工作流。
 */
public final class SessionAwareTaskExecutor implements AgentTaskExecutor {

    private final AgentTaskExecutor delegate;
    private final AgentSessionService sessions;
    private final ProjectStatePort state;
    private final Clock clock;

    public SessionAwareTaskExecutor(
            AgentTaskExecutor delegate,
            AgentSessionService sessions,
            ProjectStatePort state,
            Clock clock) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.sessions = Objects.requireNonNull(sessions, "sessions");
        this.state = Objects.requireNonNull(state, "state");
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    @Override
    public void execute(AgentTaskPayload payload) {
        Objects.requireNonNull(payload, "payload");
        Optional<SessionRequest> maybeRequest = SessionRequests.of(payload, state);
        if (maybeRequest.isEmpty()) {
            delegate.execute(payload);
            return;
        }
        SessionRequest request = maybeRequest.get();
        WorkflowInstance instance = state.workflow(payload.workflowId()).orElseThrow();
        Instant now = clock.instant();
        AgentSession session = sessions.openOrResume(
                request, ContextAssembler.ROLE_SPEC_VERSION, inputVersions(instance), now);
        String sessionId = session.sessionId();
        AgentRun.Role role = request.role();
        String projectId = request.projectId();

        sessions.append(
                sessionId,
                projectId,
                role,
                EntryType.RUN_EVENT,
                "{\"event\":\"STARTED\",\"task\":\"" + payload.stepKey() + "\"}",
                payload.idempotencyKey() + "-started",
                now);
        try {
            delegate.execute(payload);
        } catch (RuntimeException e) {
            sessions.append(
                    sessionId,
                    projectId,
                    role,
                    EntryType.RUN_EVENT,
                    "{\"event\":\"FAILED\",\"task\":\"" + payload.stepKey() + "\"}",
                    payload.idempotencyKey() + "-failed",
                    clock.instant());
            sessions.invalidateOrphans(sessionId, projectId, role);
            throw e;
        }

        Map<String, String> artifactVersions = artifactVersions(instance);
        long upToSequence = sessions.require(sessionId, projectId, role).lastSequence();
        sessions.commitEntries(sessionId, projectId, role, upToSequence, primaryVersion(artifactVersions));
        sessions.checkpoint(
                sessionId, projectId, role, artifactVersions, payload.idempotencyKey() + "-checkpoint", clock.instant());
    }

    private Map<String, String> inputVersions(WorkflowInstance instance) {
        Map<String, String> versions = new LinkedHashMap<>();
        if (instance.boundBaselineVersion() != null) {
            versions.put("requirementBaseline", instance.boundBaselineVersion());
        }
        versions.put("template", instance.templateVersion());
        return Map.copyOf(versions);
    }

    private Map<String, String> artifactVersions(WorkflowInstance instance) {
        Map<String, String> versions = new LinkedHashMap<>(inputVersions(instance));
        state.latestRevision(instance.projectId(), ArtifactType.PRD)
                .ifPresent(revision -> versions.put("prd", revision.version().toString()));
        state.latestRevision(instance.projectId(), ArtifactType.REVIEW_REPORT)
                .ifPresent(revision -> versions.put("reviewReport", revision.version().toString()));
        state.latestRevision(instance.projectId(), ArtifactType.EXPERT_MEMO)
                .ifPresent(revision -> versions.put("expertMemo", revision.version().toString()));
        return Map.copyOf(versions);
    }

    private static String primaryVersion(Map<String, String> artifactVersions) {
        for (String key : new String[] {"prd", "reviewReport", "expertMemo", "requirementBaseline", "template"}) {
            String version = artifactVersions.get(key);
            if (version != null) {
                return version;
            }
        }
        return null;
    }
}
