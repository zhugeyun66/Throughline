package io.throughline.application.fake;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.artifact.AgentRun;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 可回放假 Agent：响应完全由脚本决定，调用记录用于验证输入隔离与重试。
 */
class ReplayableFakeAgentsTest {

    private static final String PAYLOAD = "{\"contractVersion\":\"1.0.0\"}";

    private final AgentTask task = new AgentTask(
            "requirement-analysis",
            AgentRun.Role.REQUIREMENT_ANALYST,
            "role-spec/1.0.0",
            UUID.randomUUID(),
            "project-1",
            Map.of(),
            Duration.ofMinutes(1),
            "run-1",
            1);

    @Test
    void scriptReplaysInOrderThenRepeatsLastReply() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST,
                "requirement-analysis",
                List.of(ScriptedReply.json("first"), ScriptedReply.json("second")))));

        assertThat(script.next(AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis").payload()).isEqualTo("first");
        assertThat(script.next(AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis").payload()).isEqualTo("second");
        assertThat(script.next(AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis").payload()).isEqualTo("second");
    }

    @Test
    void unknownStepKeyFails() {
        FakeAgentScript script = FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis", List.of(ScriptedReply.json(PAYLOAD)))));

        assertThatThrownBy(() -> script.next(AgentRun.Role.PRD_AUTHOR, "prd-drafting"))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void scriptCanBeLoadedFromJsonAndResource() {
        String json = """
                {
                  "steps": [
                    {
                      "role": "REQUIREMENT_ANALYST",
                      "stepKey": "requirement-analysis",
                      "replies": [
                        { "kind": "JSON", "payload": { "contractVersion": "1.0.0" } },
                        { "kind": "TIMEOUT", "message": "超时" }
                      ]
                    }
                  ]
                }
                """;

        FakeAgentScript script = FakeAgentScript.fromJson(json);

        assertThat(script.next(AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis").payload())
                .isEqualTo("{\"contractVersion\":\"1.0.0\"}");
        assertThat(script.next(AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis").kind())
                .isEqualTo(ScriptedReply.Kind.TIMEOUT);
        assertThatThrownBy(() -> FakeAgentScript.fromResource("fake/not-there.json"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> FakeAgentScript.fromJson("不是 JSON")).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void fakeAgentsRecordInvocationsAndDeclareContract() {
        ReplayableFakeAgents agents = new ReplayableFakeAgents(FakeAgentScript.of(List.of(
                new FakeAgentScript.Entry(
                        AgentRun.Role.REQUIREMENT_ANALYST,
                        "requirement-analysis",
                        List.of(ScriptedReply.json(PAYLOAD))))));

        var response = agents.analyze(task, input());

        assertThat(response.contractId()).isEqualTo(ContractRef.REQUIREMENT_ANALYSIS.contractId());
        assertThat(response.contractVersion()).isEqualTo("1.0.0");
        assertThat(agents.invocations()).singleElement().satisfies(invocation -> {
            assertThat(invocation.role()).isEqualTo(AgentRun.Role.REQUIREMENT_ANALYST);
            assertThat(invocation.stepKey()).isEqualTo("requirement-analysis");
            assertThat(invocation.failure()).isNull();
        });
        assertThat(agents.invocationsOf(AgentRun.Role.PRD_AUTHOR)).isEmpty();
    }

    @Test
    void fakeAgentsInjectFailures() {
        ReplayableFakeAgents timeout = agentsWith(ScriptedReply.timeout("超时"));
        ReplayableFakeAgents transport = agentsWith(ScriptedReply.transportError("连接失败"));
        ReplayableFakeAgents cancelled = agentsWith(ScriptedReply.cancelled("取消"));

        assertThatThrownBy(() -> timeout.analyze(task, input()))
                .isInstanceOf(AgentInvocationException.class)
                .satisfies(thrown -> assertThat(((AgentInvocationException) thrown).kind())
                        .isEqualTo(AgentInvocationException.Kind.TIMEOUT));
        assertThatThrownBy(() -> transport.analyze(task, input())).isInstanceOf(AgentInvocationException.class);
        assertThatThrownBy(() -> cancelled.analyze(task, input())).isInstanceOf(AgentInvocationException.class);
        assertThat(timeout.invocations()).singleElement()
                .satisfies(invocation -> assertThat(invocation.failure()).isEqualTo("超时"));
    }

    @Test
    void scriptedReplyValidatesPayload() {
        assertThatThrownBy(() -> ScriptedReply.json(" ")).isInstanceOf(IllegalArgumentException.class);
    }

    private static ReplayableFakeAgents agentsWith(ScriptedReply reply) {
        return new ReplayableFakeAgents(FakeAgentScript.of(List.of(new FakeAgentScript.Entry(
                AgentRun.Role.REQUIREMENT_ANALYST, "requirement-analysis", List.of(reply)))));
    }

    private static RequirementAnalysisInput input() {
        return new RequirementAnalysisInput(
                "role-spec/1.0.0",
                "梳理需求",
                "原始需求",
                List.of(),
                null,
                List.of(),
                List.of(),
                ContractRef.REQUIREMENT_ANALYSIS);
    }
}
