package io.throughline.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.command.ProductDesignAdviceService;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.contract.ProductDesignAdviceResult;
import io.throughline.application.fake.FakeAgentScript;
import io.throughline.application.fake.ScriptedReply;
import io.throughline.application.step.AgentStepFailedException;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.support.Json;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.artifact.AgentRun;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowState;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/**
 * 产品方案顾问：可选角色，只提供建议，不写正式产物（技术方案 §9.1）。
 */
class ProductDesignAdviceServiceTest {

    @Test
    void advisorReturnsValidatedAdviceWithoutChangingState() {
        ClosedLoopFixture fixture = new ClosedLoopFixture(script(ScriptedReply.json(Json.toJson(advice()))));
        UUID workflowId = fixture.startAndClarify();
        fixture.requirementCommands.confirmBaseline(
                workflowId, ActorRole.PRODUCT_DECISION_MAKER, "confirm-1", ClosedLoopFixture.NOW);

        ProductDesignAdviceResult result = service(fixture).advise(
                workflowId, "登录方案", "是否引入第三方风控？", ClosedLoopFixture.NOW);

        assertThat(result.options()).singleElement()
                .satisfies(option -> assertThat(option.optionId()).isEqualTo("O-1"));
        assertThat(result.introducesNewDecision()).isFalse();
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.PRD_DRAFTING);
    }

    @Test
    void invalidAdviceFailsWithoutChangingState() {
        ClosedLoopFixture fixture = new ClosedLoopFixture(script(ScriptedReply.json("{\"contractVersion\":\"1.0.0\"}")));
        UUID workflowId = fixture.startAndClarify();
        fixture.requirementCommands.confirmBaseline(
                workflowId, ActorRole.PRODUCT_DECISION_MAKER, "confirm-1", ClosedLoopFixture.NOW);

        assertThatThrownBy(() -> service(fixture).advise(
                        workflowId, "登录方案", "是否引入第三方风控？", ClosedLoopFixture.NOW))
                .isInstanceOf(AgentStepFailedException.class);
        assertThat(fixture.state(workflowId)).isEqualTo(WorkflowState.PRD_DRAFTING);
    }

    @Test
    void unknownWorkflowIsRejected() {
        ClosedLoopFixture fixture = new ClosedLoopFixture(script(ScriptedReply.json(Json.toJson(advice()))));

        assertThatThrownBy(() -> service(fixture).advise(
                        UUID.randomUUID(), "登录方案", "是否引入第三方风控？", ClosedLoopFixture.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static ProductDesignAdviceService service(ClosedLoopFixture fixture) {
        return new ProductDesignAdviceService(
                fixture.store,
                new InMemoryTemplateCatalog(fixture.template),
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                fixture.agents);
    }

    private static ProductDesignAdviceResult advice() {
        return new ProductDesignAdviceResult(
                "1.0.0",
                "登录方案",
                "自建与第三方风控的取舍",
                List.of(new ProductDesignAdviceResult.Option(
                        "O-1", "自建风控", "在平台内实现锁定规则", "成本高但可控", "需要额外排期")),
                "建议自建",
                List.of("排期风险"),
                List.of("F-1"),
                false);
    }

    private static FakeAgentScript script(ScriptedReply reply) {
        return FakeAgentScript.of(List.of(
                new FakeAgentScript.Entry(
                        AgentRun.Role.REQUIREMENT_ANALYST,
                        "requirement-analysis",
                        List.of(
                                ScriptedReply.json(Json.toJson(
                                        io.throughline.application.fake.ClosedLoopScript.analysisWithQuestion())),
                                ScriptedReply.json(Json.toJson(
                                        io.throughline.application.fake.ClosedLoopScript.analysisReady())))),
                new FakeAgentScript.Entry(
                        AgentRun.Role.PRODUCT_DESIGN_ADVISOR, "product-design-advice", List.of(reply))));
    }
}
