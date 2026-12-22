package io.throughline.application.port;

import io.throughline.application.context.ClarificationExchange;
import io.throughline.application.context.ProjectBrief;
import io.throughline.application.context.VersionedFinding;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ExpertConsultation;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.workflow.WorkflowCommand;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * 一次 Agent 步骤结果的原子提交内容（技术方案 §12）。
 *
 * <p>状态迁移、领域事件、待执行任务、正式产物修订与门禁相关聚合写入在同一个数据库事务中提交；
 * 任何一步失败整体回滚。命令为空表示只落数据、不推进状态（例如记录失败的 Agent 运行）。
 *
 * @param workflowId             工作流标识
 * @param projectId              项目标识
 * @param command                状态迁移命令，可为空
 * @param artifactRevisions      正式产物修订
 * @param outboxTasks            待执行任务
 * @param baselines              需求基线版本（候选或冻结）
 * @param coverages              PRD 覆盖关系
 * @param findings               评审问题（带所属 PRD 版本）
 * @param consultations          专家咨询记录
 * @param decisions              用户决策
 * @param clarificationExchanges 澄清问答
 * @param agentRuns              Agent 运行记录
 * @param brief                  原始需求
 */
public record StepCommit(
        UUID workflowId,
        String projectId,
        WorkflowCommand command,
        List<ArtifactRevisionDraft> artifactRevisions,
        List<OutboxTaskRequest> outboxTasks,
        List<RequirementBaseline> baselines,
        List<PrdCoverage> coverages,
        List<VersionedFinding> findings,
        List<ExpertConsultation> consultations,
        List<Decision> decisions,
        List<ClarificationExchange> clarificationExchanges,
        List<AgentRun> agentRuns,
        ProjectBrief brief) {

    public StepCommit {
        Objects.requireNonNull(workflowId, "workflowId");
        Objects.requireNonNull(projectId, "projectId");
        artifactRevisions = copy(artifactRevisions);
        outboxTasks = copy(outboxTasks);
        baselines = copy(baselines);
        coverages = copy(coverages);
        findings = copy(findings);
        consultations = copy(consultations);
        decisions = copy(decisions);
        clarificationExchanges = copy(clarificationExchanges);
        agentRuns = copy(agentRuns);
    }

    public static Builder builder(UUID workflowId, String projectId) {
        return new Builder(workflowId, projectId);
    }

    private static <T> List<T> copy(List<T> values) {
        return values == null ? List.of() : List.copyOf(values);
    }

    /** 步骤提交内容构造器。 */
    public static final class Builder {

        private final UUID workflowId;
        private final String projectId;
        private final List<ArtifactRevisionDraft> artifactRevisions = new ArrayList<>();
        private final List<OutboxTaskRequest> outboxTasks = new ArrayList<>();
        private final List<RequirementBaseline> baselines = new ArrayList<>();
        private final List<PrdCoverage> coverages = new ArrayList<>();
        private final List<VersionedFinding> findings = new ArrayList<>();
        private final List<ExpertConsultation> consultations = new ArrayList<>();
        private final List<Decision> decisions = new ArrayList<>();
        private final List<ClarificationExchange> clarificationExchanges = new ArrayList<>();
        private final List<AgentRun> agentRuns = new ArrayList<>();
        private WorkflowCommand command;
        private ProjectBrief brief;

        private Builder(UUID workflowId, String projectId) {
            this.workflowId = Objects.requireNonNull(workflowId, "workflowId");
            this.projectId = Objects.requireNonNull(projectId, "projectId");
        }

        public Builder command(WorkflowCommand value) {
            this.command = value;
            return this;
        }

        public Builder artifact(ArtifactRevisionDraft value) {
            artifactRevisions.add(value);
            return this;
        }

        public Builder outboxTask(OutboxTaskRequest value) {
            outboxTasks.add(value);
            return this;
        }

        public Builder baseline(RequirementBaseline value) {
            baselines.add(value);
            return this;
        }

        public Builder coverage(PrdCoverage value) {
            coverages.add(value);
            return this;
        }

        public Builder finding(VersionedFinding value) {
            findings.add(value);
            return this;
        }

        public Builder consultation(ExpertConsultation value) {
            consultations.add(value);
            return this;
        }

        public Builder decision(Decision value) {
            decisions.add(value);
            return this;
        }

        public Builder exchange(ClarificationExchange value) {
            clarificationExchanges.add(value);
            return this;
        }

        public Builder agentRun(AgentRun value) {
            agentRuns.add(value);
            return this;
        }

        public Builder brief(ProjectBrief value) {
            this.brief = value;
            return this;
        }

        public StepCommit build() {
            return new StepCommit(
                    workflowId, projectId, command, artifactRevisions, outboxTasks, baselines, coverages,
                    findings, consultations, decisions, clarificationExchanges, agentRuns, brief);
        }
    }
}
