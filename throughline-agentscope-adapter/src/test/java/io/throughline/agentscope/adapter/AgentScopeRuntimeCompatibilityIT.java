package io.throughline.agentscope.adapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.agentscope.core.ReActAgent;
import io.agentscope.core.agent.RuntimeContext;
import io.agentscope.core.message.Msg;
import io.agentscope.core.message.TextBlock;
import io.agentscope.core.state.AgentStateStore;
import io.throughline.agentcontext.AgentSession;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentcontext.CrossProjectAccessException;
import io.throughline.agentcontext.SessionRequest;
import io.throughline.artifact.AgentRun;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * AgentScope 2.0.5 运行期兼容性验证（ADR-0001 影响项）。
 *
 * <p>用脚本化假模型真实跑一次 ReActAgent：会话状态经平台的项目作用域状态存储落库，
 * 第二次调用复用同一会话，跨项目调用被拒绝。
 */
class AgentScopeRuntimeCompatibilityIT extends AbstractAgentScopeIT {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String OTHER_PROJECT_ID = "project-2";
    private static final UUID WORKFLOW_ID = UUID.randomUUID();

    @Autowired
    private AgentStateStore stateStore;

    @Autowired
    private AgentSessionService sessions;

    @Test
    void realAgentScopeRunPersistsSessionStateOnPlatformStack() {
        AgentSession session = openSession();
        ScriptedModel model = new ScriptedModel("已按模板编写 PRD");
        ReActAgent agent = agent(model);

        Msg reply = agent.call("请编写 PRD", context(session.sessionId(), PROJECT_ID)).block(Duration.ofSeconds(30));

        assertThat(reply).isNotNull();
        assertThat(textOf(reply)).contains("已按模板编写 PRD");
        assertThat(model.calls()).isEqualTo(1);
        assertThat(stateRows(session.sessionId())).isEqualTo(1);

        agent.call("请补充异常分支", context(session.sessionId(), PROJECT_ID)).block(Duration.ofSeconds(30));

        assertThat(model.calls()).isEqualTo(2);
        assertThat(stateRows(session.sessionId())).isEqualTo(1);
        assertThat(stateVersion(session.sessionId())).isGreaterThan(1);
    }

    @Test
    void crossProjectRunIsRejected() {
        AgentSession session = openSession();
        ReActAgent agent = agent(new ScriptedModel("不应执行"));

        assertThatThrownBy(() -> agent.call("请编写 PRD", context(session.sessionId(), OTHER_PROJECT_ID))
                        .block(Duration.ofSeconds(30)))
                .isInstanceOf(CrossProjectAccessException.class);
    }

    private static String textOf(Msg message) {
        return message.getContent().stream()
                .filter(TextBlock.class::isInstance)
                .map(block -> ((TextBlock) block).getText())
                .collect(java.util.stream.Collectors.joining());
    }

    private ReActAgent agent(ScriptedModel model) {
        return ReActAgent.builder()
                .name("prd-author")
                .sysPrompt("你是 PRD 作者，只能按冻结需求与模板编写。")
                .model(model)
                .stateStore(stateStore)
                .maxIters(1)
                .build();
    }

    private RuntimeContext context(String sessionId, String projectId) {
        return RuntimeContext.builder().sessionId(sessionId).userId(projectId).build();
    }

    private AgentSession openSession() {
        return sessions.openOrResume(
                new SessionRequest("default", PROJECT_ID, WORKFLOW_ID, AgentRun.Role.PRD_AUTHOR,
                        "运行期兼容性验证", "REQ-v1.0--TPL-v1.0"),
                "role-spec/1.0.0",
                Map.of(),
                NOW);
    }

    private int stateRows(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM agentscope_runtime.agentscope_sessions WHERE session_id = ? AND state_key = 'agent_state'",
                Integer.class,
                PROJECT_ID + ":" + sessionId);
    }

    private long stateVersion(String sessionId) {
        return jdbcTemplate.queryForObject(
                "SELECT version FROM agentscope_runtime.agentscope_sessions WHERE session_id = ? AND state_key = 'agent_state'",
                Long.class,
                PROJECT_ID + ":" + sessionId);
    }
}
