package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.application.command.CommandDependencies;
import io.throughline.application.command.ExportCommandService;
import io.throughline.application.command.RequirementCommandService;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.ReplayableFakeAgents;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.security.Actor;
import io.throughline.application.security.AuditRecorder;
import io.throughline.application.step.PrdWorkflowTaskExecutor;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.step.StepDependencies;
import io.throughline.application.task.AgentTaskPayload;
import io.throughline.application.task.AgentTaskType;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.AgentRun;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.TemplateVersion;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.artifact.ClarificationExchangeRepository;
import io.throughline.persistence.artifact.ExpertConsultationRepository;
import io.throughline.persistence.artifact.PrdCoverageRepository;
import io.throughline.persistence.artifact.RequirementBaselineRepository;
import io.throughline.persistence.artifact.ReviewFindingRepository;
import io.throughline.persistence.audit.AuditLogRepository;
import io.throughline.persistence.outbox.AgentTaskOutboxHandler;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.outbox.OutboxWorker;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.workflow.ActorRole;
import io.throughline.workflow.VersionConflictException;
import io.throughline.workflow.WorkflowPolicy;
import io.throughline.workflow.WorkflowState;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 端到端闭环落库验证：澄清 → 冻结 → 编写 → 专家咨询 → 结构校验 → 评审 → 修订 → 复查 → 验收 → 导出。
 *
 * <p>假 Agent 通过 Outbox Worker 驱动，状态迁移、产物修订、评审问题、专家咨询、覆盖关系与运行记录
 * 全部落到 PostgreSQL；同一任务重复投递不产生重复产物。
 */
class PrdWorkflowClosedLoopIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final WorkflowPolicy POLICY = WorkflowPolicy.defaults();
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final Actor OWNER = new Actor("owner-1", ActorRole.PRODUCT_DECISION_MAKER);
    private static final Actor MEMBER = new Actor("member-1", ActorRole.PROJECT_MEMBER);

    @Autowired
    private ProjectStatePort statePort;

    @Autowired
    private StepCommitPort commitPort;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private JsonCodec jsonCodec;

    @Autowired
    private ArtifactRepository artifactRepository;

    @Autowired
    private RequirementBaselineRepository baselineRepository;

    @Autowired
    private ReviewFindingRepository findingRepository;

    @Autowired
    private ExpertConsultationRepository consultationRepository;

    @Autowired
    private ClarificationExchangeRepository exchangeRepository;

    @Autowired
    private PrdCoverageRepository coverageRepository;

    @Autowired
    private AuditRecorder auditRecorder;

    @Autowired
    private AuditLogRepository auditLogRepository;

    private TemplateVersion template;
    private ReplayableFakeAgents agents;
    private PrdWorkflowTaskExecutor executor;
    private OutboxWorker worker;
    private RequirementCommandService requirementCommands;
    private ExportCommandService exportCommands;

    @BeforeEach
    void setUp() {
        template = StandardPrdTemplate.publish(NOW);
        agents = new ReplayableFakeAgents(ClosedLoopScript.happyPath(template));
        StepDependencies stepDependencies = new StepDependencies(
                statePort,
                commitPort,
                new InMemoryTemplateCatalog(template),
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                POLICY,
                CLOCK);
        executor = new PrdWorkflowTaskExecutor(stepDependencies, agents, agents, agents, agents);
        worker = new OutboxWorker(
                outboxRepository,
                List.of(new AgentTaskOutboxHandler(jsonCodec, executor)),
                Duration.ofMinutes(5),
                CLOCK);
        CommandDependencies commandDependencies = new CommandDependencies(
                statePort, commitPort, POLICY, CLOCK, (projectId, actorId, roles) -> {
                }, auditRecorder);
        requirementCommands = new RequirementCommandService(commandDependencies);
        exportCommands = new ExportCommandService(commandDependencies);
    }

    @Test
    void closedLoopRunsThroughOutboxAndPersistsEveryArtifact() {
        UUID workflowId = requirementCommands.startWorkflow(
                PROJECT_ID, template.version(), "原始需求", OWNER, "start-1", NOW);
        drainOutbox();
        assertThat(state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);

        String exchangeId = exchangeRepository.findByProject(PROJECT_ID).get(0).exchangeId();
        requirementCommands.submitClarificationAnswers(
                workflowId, Map.of(exchangeId, "锁定 15 分钟"), MEMBER, version(workflowId), "answer-1", NOW);
        drainOutbox();
        assertThat(state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);

        requirementCommands.confirmBaseline(workflowId, OWNER, version(workflowId), "confirm-1", NOW);
        drainOutbox();

        assertThat(state(workflowId)).isEqualTo(WorkflowState.ACCEPTANCE_READY);
        assertThat(artifactRepository.findRevisions(PROJECT_ID, ArtifactType.PRD))
                .extracting(revision -> revision.version().toString())
                .containsExactly("PRD-v1.0", "PRD-v1.1");
        assertThat(artifactRepository.findRevisions(PROJECT_ID, ArtifactType.REVIEW_REPORT)).hasSize(2);
        assertThat(baselineRepository.find(PROJECT_ID, ArtifactVersion.parse("REQ-v1.1")).orElseThrow().status())
                .isEqualTo(RequirementBaseline.Status.FROZEN);
        assertThat(consultationRepository.findByProject(PROJECT_ID)).hasSize(2);
        assertThat(findingRepository.findLatestOpen(PROJECT_ID)).isEmpty();
        assertThat(coverageRepository.find(PROJECT_ID, ArtifactVersion.parse("PRD-v1.1"))).isPresent();
        assertThat(exchangeRepository.findByProject(PROJECT_ID))
                .singleElement()
                .satisfies(exchange -> assertThat(exchange.isAnswered()).isTrue());
        assertThat(agentRuns()).isNotEmpty()
                .allSatisfy(status -> assertThat(status).isEqualTo("SUCCEEDED"));
        assertThat(countOutbox()).isZero();

        String exported = exportCommands.export(workflowId, OWNER, version(workflowId), "export-1", NOW);

        assertThat(exported).isEqualTo("PRD-v1.1");
        assertThat(state(workflowId)).isEqualTo(WorkflowState.EXPORTED);
        assertThat(statePort.workflow(workflowId).orElseThrow().exportedPrdVersion()).isEqualTo("PRD-v1.1");
        assertThat(auditLogRepository.findByProject(PROJECT_ID))
                .extracting(io.throughline.application.security.AuditEntry::action)
                .containsExactly("CONFIRM_BASELINE", "EXPORT_PRD");
    }

    @Test
    void staleExpectedVersionIsRejectedWithoutSideEffects() {
        UUID workflowId = requirementCommands.startWorkflow(
                PROJECT_ID, template.version(), "原始需求", OWNER, "start-1", NOW);
        drainOutbox();
        String exchangeId = exchangeRepository.findByProject(PROJECT_ID).get(0).exchangeId();
        requirementCommands.submitClarificationAnswers(
                workflowId, Map.of(exchangeId, "锁定 15 分钟"), MEMBER, version(workflowId), "answer-1", NOW);
        drainOutbox();

        assertThatThrownBy(() -> requirementCommands.confirmBaseline(
                        workflowId, OWNER, version(workflowId) - 1, "confirm-stale", NOW))
                .isInstanceOf(VersionConflictException.class);

        assertThat(state(workflowId)).isEqualTo(WorkflowState.WAITING_BASELINE_CONFIRM);
        assertThat(auditLogRepository.findByProject(PROJECT_ID)).isEmpty();
    }

    @Test
    void replayedTaskDoesNotAdvanceWorkflowOrDuplicateBaseline() {
        UUID workflowId = requirementCommands.startWorkflow(
                PROJECT_ID, template.version(), "原始需求", OWNER, "start-1", NOW);
        drainOutbox();
        assertThat(state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(baselineRepository.findVersions(PROJECT_ID)).hasSize(1);

        executor.execute(AgentTaskPayload.of(
                AgentTaskType.REQUIREMENT_ANALYSIS, workflowId, PROJECT_ID, "requirement-analysis", "start-1-analysis"));

        assertThat(state(workflowId)).isEqualTo(WorkflowState.WAITING_USER_CLARIFICATION);
        assertThat(baselineRepository.findVersions(PROJECT_ID)).hasSize(1);
        assertThat(agents.invocationsOf(AgentRun.Role.REQUIREMENT_ANALYST)).hasSize(1);
    }

    private void drainOutbox() {
        for (int attempt = 0; attempt < 50; attempt++) {
            if (worker.processNext("worker-1").isEmpty()) {
                return;
            }
        }
        throw new IllegalStateException("后台任务未收敛");
    }

    private WorkflowState state(UUID workflowId) {
        return statePort.workflow(workflowId).orElseThrow().state();
    }

    private long version(UUID workflowId) {
        return statePort.workflow(workflowId).orElseThrow().version();
    }

    private List<String> agentRuns() {
        return jdbcTemplate.queryForList("SELECT status FROM throughline.agent_run", String.class);
    }

    private int countOutbox() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.outbox_event WHERE status <> 'PROCESSED'", Integer.class);
        return count == null ? 0 : count;
    }
}
