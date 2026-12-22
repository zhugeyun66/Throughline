package io.throughline.application.fake;

import io.throughline.application.agent.AgentInvocationException;
import io.throughline.application.agent.AgentRawResponse;
import io.throughline.application.agent.AgentTask;
import io.throughline.application.agent.PrdAuthorPort;
import io.throughline.application.agent.PrdReviewerPort;
import io.throughline.application.agent.ProductDesignAdvisorPort;
import io.throughline.application.agent.ProductExpertPort;
import io.throughline.application.agent.RequirementAnalystPort;
import io.throughline.application.contract.ContractRef;
import io.throughline.application.input.ExpertConsultationInput;
import io.throughline.application.input.PrdAuthoringInput;
import io.throughline.application.input.PrdReviewInput;
import io.throughline.application.input.ProductDesignInput;
import io.throughline.application.input.RequirementAnalysisInput;
import io.throughline.artifact.AgentRun;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * 可回放的假 Agent 适配器：五个角色端口的统一实现（技术方案 §17）。
 *
 * <p>用于在没有真实 Codex / WorkBuddy 的情况下跑通闭环与契约测试：
 * 响应完全由脚本决定，不调用任何模型；每次调用都会记录输入包，便于验证上下文隔离。
 */
public final class ReplayableFakeAgents
        implements RequirementAnalystPort, ProductDesignAdvisorPort, PrdAuthorPort, PrdReviewerPort, ProductExpertPort {

    private final FakeAgentScript script;
    private final List<RecordedInvocation> invocations = new CopyOnWriteArrayList<>();

    public ReplayableFakeAgents(FakeAgentScript script) {
        this.script = Objects.requireNonNull(script, "script");
    }

    /** 全部调用记录，按调用顺序。 */
    public List<RecordedInvocation> invocations() {
        return List.copyOf(invocations);
    }

    /** 指定角色的调用记录。 */
    public List<RecordedInvocation> invocationsOf(AgentRun.Role role) {
        return invocations.stream().filter(invocation -> invocation.role() == role).toList();
    }

    @Override
    public AgentRawResponse analyze(AgentTask task, RequirementAnalysisInput input) {
        return respond(task, input, input.contract());
    }

    @Override
    public AgentRawResponse advise(AgentTask task, ProductDesignInput input) {
        return respond(task, input, input.contract());
    }

    @Override
    public AgentRawResponse draft(AgentTask task, PrdAuthoringInput input) {
        return respond(task, input, input.contract());
    }

    @Override
    public AgentRawResponse review(AgentTask task, PrdReviewInput input) {
        return respond(task, input, input.contract());
    }

    @Override
    public AgentRawResponse consult(AgentTask task, ExpertConsultationInput input) {
        return respond(task, input, input.contract());
    }

    private AgentRawResponse respond(AgentTask task, Object input, ContractRef contract) {
        ScriptedReply reply = script.next(task.role(), task.taskId());
        switch (reply.kind()) {
            case JSON -> {
                AgentRawResponse response = new AgentRawResponse(
                        contract.contractId(),
                        contract.version(),
                        reply.payload(),
                        120,
                        240,
                        BigDecimal.ZERO,
                        "fake-session-" + task.taskId());
                invocations.add(new RecordedInvocation(task.role(), task.taskId(), task, input, response, null));
                return response;
            }
            case TIMEOUT -> {
                return fail(task, input, AgentInvocationException.timeout(message(reply)));
            }
            case TRANSPORT_ERROR -> {
                return fail(task, input, AgentInvocationException.transport(message(reply), null));
            }
            default -> {
                return fail(task, input, AgentInvocationException.cancelled(message(reply)));
            }
        }
    }

    private AgentRawResponse fail(AgentTask task, Object input, AgentInvocationException exception) {
        invocations.add(new RecordedInvocation(task.role(), task.taskId(), task, input, null, exception.getMessage()));
        throw exception;
    }

    private static String message(ScriptedReply reply) {
        return reply.message() == null ? reply.kind().name() : reply.message();
    }
}
