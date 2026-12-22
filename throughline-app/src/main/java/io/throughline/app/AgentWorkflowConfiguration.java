package io.throughline.app;

import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentscope.adapter.SessionAwareTaskExecutor;
import io.throughline.application.agent.PrdAuthorPort;
import io.throughline.application.agent.PrdReviewerPort;
import io.throughline.application.agent.ProductExpertPort;
import io.throughline.application.agent.RequirementAnalystPort;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.step.PrdWorkflowTaskExecutor;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.step.StepDependencies;
import io.throughline.application.task.AgentTaskExecutor;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.persistence.outbox.AgentTaskOutboxHandler;
import io.throughline.persistence.outbox.TypedOutboxHandler;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import java.time.Instant;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 真实连接器的工作流装配：把角色端口接到步骤执行器，再挂上会话生命周期与 Outbox 桥接。
 *
 * <p>只有当四个角色端口都存在（即 Codex 与 WorkBuddy 连接器都已启用）时才装配；
 * 否则应用仍可用可回放 Fake 驱动（测试与本地演示）。
 */
@Configuration
public class AgentWorkflowConfiguration {

    /** 模板目录：模板包持久化落地前的占位实现；AI 工具网关等只读能力也依赖它。 */
    @Bean
    @ConditionalOnMissingBean(io.throughline.application.port.TemplateCatalog.class)
    public io.throughline.application.port.TemplateCatalog agentTemplateCatalog() {
        return new InMemoryTemplateCatalog(StandardPrdTemplate.publish(Instant.now()));
    }

    @Bean
    @ConditionalOnBean({RequirementAnalystPort.class, PrdAuthorPort.class, PrdReviewerPort.class, ProductExpertPort.class})
    public AgentTaskExecutor agentTaskExecutor(
            ProjectStatePort state,
            StepCommitPort commits,
            AgentSessionService sessions,
            io.throughline.application.port.TemplateCatalog templateCatalog,
            RequirementAnalystPort analyst,
            PrdAuthorPort author,
            PrdReviewerPort reviewer,
            ProductExpertPort expert,
            WorkflowPolicy policy,
            Clock clock) {
        StepDependencies dependencies = new StepDependencies(
                state,
                commits,
                templateCatalog,
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                policy,
                clock);
        PrdWorkflowTaskExecutor steps =
                new PrdWorkflowTaskExecutor(dependencies, analyst, author, reviewer, expert);
        return new SessionAwareTaskExecutor(steps, sessions, state, clock);
    }

    @Bean
    @ConditionalOnBean(AgentTaskExecutor.class)
    public TypedOutboxHandler agentTaskOutboxHandler(JsonCodec jsonCodec, AgentTaskExecutor agentTaskExecutor) {
        return new AgentTaskOutboxHandler(jsonCodec, agentTaskExecutor);
    }
}
