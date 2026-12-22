package io.throughline.agentscope.adapter;

import io.throughline.agentcontext.SessionPolicy;
import io.throughline.agentcontext.SessionRequest;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.workflow.WorkflowInstance;
import java.util.Optional;

/**
 * 任务到会话的映射：按角色与复用规则计算会话身份（技术方案 §9.4 会话边界）。
 *
 * <p>模板结构检查是确定性 Java 服务，不建模成 Agent，因此不建立会话。
 */
final class SessionRequests {

    /** 平台默认租户。 */
    static final String TENANT_ID = "default";

    private SessionRequests() {
    }

    static Optional<SessionRequest> of(AgentTaskPayload payload, ProjectStatePort state) {
        WorkflowInstance instance = state.workflow(payload.workflowId())
                .orElseThrow(() -> new IllegalArgumentException("工作流不存在：" + payload.workflowId()));
        String projectId = instance.projectId();
        return switch (payload.type()) {
            case REQUIREMENT_ANALYSIS -> Optional.of(new SessionRequest(
                    TENANT_ID, projectId, instance.id(), AgentRun.Role.REQUIREMENT_ANALYST,
                    "需求澄清", "clarify"));
            case PRD_DRAFTING, PRD_REVISION -> Optional.of(new SessionRequest(
                    TENANT_ID, projectId, instance.id(), AgentRun.Role.PRD_AUTHOR,
                    "PRD 编写与修订",
                    SessionPolicy.authorBinding(
                            instance.boundBaselineVersion() == null ? "unbound" : instance.boundBaselineVersion(),
                            instance.templateVersion())));
            case PRD_REVIEW -> {
                String prdVersion = state.latestRevision(projectId, ArtifactType.PRD)
                        .map(revision -> revision.version().toString())
                        .orElse("unknown");
                yield Optional.of(new SessionRequest(
                        TENANT_ID, projectId, instance.id(), AgentRun.Role.PRD_REVIEWER,
                        "独立评审",
                        SessionPolicy.reviewerBinding(prdVersion, instance.autoRevisionRounds() + 1)));
            }
            case EXPERT_CONSULTATION -> Optional.of(new SessionRequest(
                    TENANT_ID, projectId, instance.id(), AgentRun.Role.PRODUCT_EXPERT,
                    "专家咨询",
                    (payload.phase() == null ? "ON_DEMAND" : payload.phase())
                            + "-" + (payload.topic() == null ? payload.stepKey() : payload.topic())));
            case STRUCTURE_VALIDATION -> Optional.empty();
        };
    }
}
