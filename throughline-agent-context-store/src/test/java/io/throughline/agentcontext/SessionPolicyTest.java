package io.throughline.agentcontext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.AgentRun;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 会话身份与复用规则（技术方案 §9.4 会话边界）。
 */
class SessionPolicyTest {

    private static final UUID WORKFLOW_ID = UUID.fromString("11111111-2222-3333-4444-555555555555");

    @Test
    void sessionIdCombinesRoleProjectWorkflowAndBinding() {
        SessionRequest analyst = request(AgentRun.Role.REQUIREMENT_ANALYST, "clarify");
        SessionRequest reviewer = request(AgentRun.Role.PRD_REVIEWER, "PRD-v1.0--round-1");

        assertThat(SessionPolicy.sessionId(analyst))
                .isEqualTo("analyst-project-1-" + WORKFLOW_ID + "-clarify");
        assertThat(SessionPolicy.sessionId(reviewer))
                .isEqualTo("reviewer-project-1-" + WORKFLOW_ID + "-PRD-v1.0--round-1");
        assertThat(SessionPolicy.sessionId(analyst)).isNotEqualTo(SessionPolicy.sessionId(reviewer));
    }

    @Test
    void sessionIdIsProjectScoped() {
        SessionRequest first = request(AgentRun.Role.PRD_AUTHOR, "REQ-v1.0--TPL-v1.0");
        SessionRequest second = new SessionRequest(
                "tenant-1", "project-2", WORKFLOW_ID, AgentRun.Role.PRD_AUTHOR, "测试", "REQ-v1.0--TPL-v1.0");

        assertThat(SessionPolicy.sessionId(first)).isNotEqualTo(SessionPolicy.sessionId(second));
    }

    @Test
    void authorBindingTracksBaselineAndTemplate() {
        String first = SessionPolicy.authorBinding("REQ-v1.0", "TPL-v1.0");
        String baselineChanged = SessionPolicy.authorBinding("REQ-v1.1", "TPL-v1.0");
        String templateChanged = SessionPolicy.authorBinding("REQ-v1.0", "TPL-v2.0");

        assertThat(first).isEqualTo("REQ-v1.0--TPL-v1.0");
        assertThat(baselineChanged).isNotEqualTo(first);
        assertThat(templateChanged).isNotEqualTo(first);
    }

    @Test
    void reviewerBindingIsUniquePerRound() {
        assertThat(SessionPolicy.reviewerBinding("PRD-v1.0", 1)).isEqualTo("PRD-v1.0--round-1");
        assertThat(SessionPolicy.reviewerBinding("PRD-v1.0", 2)).isNotEqualTo(SessionPolicy.reviewerBinding("PRD-v1.0", 1));
    }

    @Test
    void bindingIsSanitizedAndRequired() {
        assertThat(SessionPolicy.sessionId(request(AgentRun.Role.PRODUCT_EXPERT, "主题/一")))
                .isEqualTo("expert-project-1-" + WORKFLOW_ID + "-主题-一");
        assertThatThrownBy(() -> request(AgentRun.Role.PRODUCT_EXPERT, " "))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static SessionRequest request(AgentRun.Role role, String binding) {
        return new SessionRequest("tenant-1", "project-1", WORKFLOW_ID, role, "测试", binding);
    }
}
