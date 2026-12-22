package io.throughline.application;

import io.throughline.application.command.CommandDependencies;
import io.throughline.application.command.ConsultationCommandService;
import io.throughline.application.command.DecisionCommandService;
import io.throughline.application.command.ExportCommandService;
import io.throughline.application.command.RequirementCommandService;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.FakeAgentScript;
import io.throughline.application.fake.ReplayableFakeAgents;
import io.throughline.application.step.PrdWorkflowTaskExecutor;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.step.StepDependencies;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.TemplateVersion;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.WorkflowInstance;
import io.throughline.workflow.WorkflowPolicy;
import io.throughline.workflow.WorkflowState;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;

/**
 * 闭环测试夹具：内存端口 + 可回放假 Agent + 应用层服务。
 */
final class ClosedLoopFixture {

    static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    static final String PROJECT_ID = "project-1";

    final WorkflowPolicy policy = WorkflowPolicy.defaults();
    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final TemplateVersion template = StandardPrdTemplate.publish(NOW);
    final InMemoryThroughline store = new InMemoryThroughline();
    final ReplayableFakeAgents agents;
    final StepDependencies stepDependencies;
    final PrdWorkflowTaskExecutor executor;
    final CommandDependencies commandDependencies;
    final RequirementCommandService requirementCommands;
    final ConsultationCommandService consultationCommands;
    final DecisionCommandService decisionCommands;
    final ExportCommandService exportCommands;

    ClosedLoopFixture() {
        this(ClosedLoopScript.happyPath(StandardPrdTemplate.publish(NOW)));
    }

    ClosedLoopFixture(FakeAgentScript script) {
        this.agents = new ReplayableFakeAgents(script);
        this.stepDependencies = new StepDependencies(
                store,
                store,
                new InMemoryTemplateCatalog(template),
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                policy,
                clock);
        this.executor = new PrdWorkflowTaskExecutor(stepDependencies, agents, agents, agents, agents);
        this.commandDependencies = new CommandDependencies(store, store, policy, clock);
        this.requirementCommands = new RequirementCommandService(commandDependencies);
        this.consultationCommands = new ConsultationCommandService(commandDependencies);
        this.decisionCommands = new DecisionCommandService(commandDependencies);
        this.exportCommands = new ExportCommandService(commandDependencies);
    }

    /** 创建工作流并排入首轮需求分析。 */
    UUID startWorkflow() {
        return requirementCommands.startWorkflow(
                PROJECT_ID, template.version(), "原始需求", ActorRole.PRODUCT_DECISION_MAKER, "start-1", NOW);
    }

    /** 创建工作流、回答澄清问题，直到等待确认需求基线。 */
    UUID startAndClarify() {
        UUID workflowId = startWorkflow();
        store.drain(executor);
        String exchangeId = store.clarificationExchanges(PROJECT_ID).get(0).exchangeId();
        requirementCommands.submitClarificationAnswers(
                workflowId,
                Map.of(exchangeId, "锁定 15 分钟"),
                ActorRole.PROJECT_MEMBER,
                "user-1",
                "answer-1",
                NOW);
        store.drain(executor);
        return workflowId;
    }

    WorkflowState state(UUID workflowId) {
        return instance(workflowId).state();
    }

    WorkflowInstance instance(UUID workflowId) {
        return store.workflow(workflowId).orElseThrow();
    }
}
