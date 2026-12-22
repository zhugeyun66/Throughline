package io.throughline.web.api;

import io.throughline.application.command.CommandDependencies;
import io.throughline.application.command.ConsultationCommandService;
import io.throughline.application.command.DecisionCommandService;
import io.throughline.application.command.ExportCommandService;
import io.throughline.application.command.RequirementCommandService;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.security.AuditRecorder;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.web.api.security.SecurityProperties;
import io.throughline.workflow.WorkflowPolicy;
import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;

/**
 * Web API 模块配置：控制器、DTO 映射、权限骨架与命令用例装配。
 *
 * <p>应用通过 {@code @Import(WebApiConfiguration.class)} 启用；端口实现来自持久化与上下文存储模块。
 */
@Configuration
@EnableConfigurationProperties(SecurityProperties.class)
@ComponentScan(basePackages = "io.throughline.web.api")
public class WebApiConfiguration {

    @Bean
    @ConditionalOnMissingBean(Clock.class)
    public Clock throughlineClock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnMissingBean(WorkflowPolicy.class)
    public WorkflowPolicy throughlineWorkflowPolicy() {
        return WorkflowPolicy.defaults();
    }

    @Bean
    public CommandDependencies commandDependencies(
            ProjectStatePort state,
            StepCommitPort commits,
            WorkflowPolicy policy,
            Clock clock,
            ProjectPermissionChecker permissions,
            AuditRecorder audit) {
        return new CommandDependencies(state, commits, policy, clock, permissions, audit);
    }

    @Bean
    public RequirementCommandService requirementCommandService(CommandDependencies dependencies) {
        return new RequirementCommandService(dependencies);
    }

    @Bean
    public ConsultationCommandService consultationCommandService(CommandDependencies dependencies) {
        return new ConsultationCommandService(dependencies);
    }

    @Bean
    public DecisionCommandService decisionCommandService(CommandDependencies dependencies) {
        return new DecisionCommandService(dependencies);
    }

    @Bean
    public ExportCommandService exportCommandService(CommandDependencies dependencies) {
        return new ExportCommandService(dependencies);
    }
}
