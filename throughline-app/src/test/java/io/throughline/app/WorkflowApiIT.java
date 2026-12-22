package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.throughline.agentcontext.AgentSessionService;
import io.throughline.agentscope.adapter.SessionAwareTaskExecutor;
import io.throughline.application.context.ContextAssembler;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.fake.ClosedLoopScript;
import io.throughline.application.fake.ReplayableFakeAgents;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.StepCommitPort;
import io.throughline.application.step.PrdWorkflowTaskExecutor;
import io.throughline.application.step.RetryingAgentStepExecutor;
import io.throughline.application.step.StepDependencies;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.TemplateVersion;
import io.throughline.persistence.audit.AuditLogRepository;
import io.throughline.persistence.outbox.AgentTaskOutboxHandler;
import io.throughline.persistence.outbox.OutboxRepository;
import io.throughline.persistence.outbox.OutboxWorker;
import io.throughline.persistence.support.JsonCodec;
import io.throughline.workflow.WorkflowPolicy;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * M7 API 契约测试：命令幂等、过期版本拒绝、无权限拒绝、查询与事件补取、SSE 订阅。
 *
 * <p>假 Agent 通过 Outbox Worker 驱动，业务动作全部走 HTTP 接口。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class WorkflowApiIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String PROJECT_ID = "project-1";
    private static final String OWNER_ID = "owner-1";
    private static final String MEMBER_ID = "member-1";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @LocalServerPort
    private int port;

    @Autowired
    private ProjectStatePort statePort;

    @Autowired
    private StepCommitPort commitPort;

    @Autowired
    private OutboxRepository outboxRepository;

    @Autowired
    private JsonCodec jsonCodec;

    @Autowired
    private AgentSessionService sessions;

    @Autowired
    private AuditLogRepository auditLogRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationContext applicationContext;

    private final HttpClient client = HttpClient.newHttpClient();
    private TemplateVersion template;
    private OutboxWorker worker;
    private List<io.throughline.persistence.outbox.TypedOutboxHandler> outboxHandlers;

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
        registry.add("throughline.security.members[0].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[0].actor", () -> OWNER_ID);
        registry.add("throughline.security.members[0].role", () -> "PRODUCT_DECISION_MAKER");
        registry.add("throughline.security.members[1].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[1].actor", () -> MEMBER_ID);
        registry.add("throughline.security.members[1].role", () -> "PROJECT_MEMBER");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE throughline.workflow_event, throughline.artifact_revision, throughline.artifact,
                               throughline.outbox_event, throughline.requirement_item, throughline.requirement_baseline,
                               throughline.review_finding, throughline.expert_consultation, throughline.decision,
                               throughline.agent_run, throughline.workflow_instance, throughline.audit_log,
                               throughline.project_brief, throughline.clarification_exchange, throughline.prd_coverage,
                               agentscope_runtime.agent_context_entry, agentscope_runtime.agent_checkpoint,
                               agentscope_runtime.agent_session, agentscope_runtime.agentscope_sessions
                CASCADE
                """);
        template = StandardPrdTemplate.publish(NOW);
        ReplayableFakeAgents agents = new ReplayableFakeAgents(ClosedLoopScript.happyPath(template));
        StepDependencies stepDependencies = new StepDependencies(
                statePort,
                commitPort,
                new InMemoryTemplateCatalog(template),
                new ContextAssembler(),
                new RetryingAgentStepExecutor(new ContractValidator()),
                WorkflowPolicy.defaults(),
                CLOCK);
        PrdWorkflowTaskExecutor steps =
                new PrdWorkflowTaskExecutor(stepDependencies, agents, agents, agents, agents);
        outboxHandlers = List.of(new AgentTaskOutboxHandler(
                jsonCodec, new SessionAwareTaskExecutor(steps, sessions, statePort, CLOCK)));
        worker = new OutboxWorker(
                outboxRepository,
                outboxHandlers,
                Duration.ofMinutes(5),
                CLOCK);
    }

    @Test
    void closedLoopRunsThroughHttpApi() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"%s","rawRequirement":"原始需求","idempotencyKey":"start-1"}
                """.formatted(template.version()),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(created.statusCode()).isEqualTo(201);
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());
        drain();
        assertThat(state(workflowId)).isEqualTo("WAITING_USER_CLARIFICATION");

        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        HttpResponse<String> answered = post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER");
        assertThat(answered.statusCode()).isEqualTo(200);
        drain();
        assertThat(state(workflowId)).isEqualTo("WAITING_BASELINE_CONFIRM");

        HttpResponse<String> confirmed = post(
                "/api/workflows/" + workflowId + "/baseline/confirmations",
                """
                {"idempotencyKey":"confirm-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(confirmed.statusCode()).isEqualTo(200);
        drain();
        assertThat(state(workflowId)).isEqualTo("ACCEPTANCE_READY");

        HttpResponse<String> exported = post(
                "/api/workflows/" + workflowId + "/export",
                """
                {"idempotencyKey":"export-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");

        assertThat(exported.statusCode()).isEqualTo(200);
        assertThat(json(exported).get("exportedPrdVersion").asText()).isEqualTo("PRD-v1.1");
        assertThat(json(exported).get("prdDownloadPath").asText())
                .isEqualTo("/api/workflows/" + workflowId + "/export/prd");
        assertThat(json(exported).get("reviewSummaryDownloadPath").asText())
                .isEqualTo("/api/workflows/" + workflowId + "/export/review-summary");
        assertThat(state(workflowId)).isEqualTo("EXPORTED");
        assertThat(auditLogRepository.findByProject(PROJECT_ID))
                .extracting(io.throughline.application.security.AuditEntry::action)
                .containsExactly("CONFIRM_BASELINE", "EXPORT_PRD");
    }

    @Test
    void exportedPrdAndReviewSummaryAreCleanAndTraceable() throws Exception {
        UUID workflowId = runToAcceptanceReady();
        HttpResponse<String> exported = export(workflowId);
        assertThat(exported.statusCode()).isEqualTo(200);

        HttpResponse<String> prd = get("/api/workflows/" + workflowId + "/export/prd");
        assertThat(prd.statusCode()).isEqualTo(200);
        assertThat(prd.headers().firstValue("Content-Type").orElse("")).startsWith("text/markdown");
        assertThat(prd.headers().firstValue("Content-Disposition").orElse("")).contains("PRD-v1.1.md");
        assertThat(prd.headers().firstValue("X-Content-Type-Options").orElse("")).isEqualTo("nosniff");
        assertThat(prd.body())
                .contains("# 示例产品 PRD")
                .contains("> - PRD 版本：PRD-v1.1")
                .contains("> - 需求基线版本：REQ-v1.1")
                .contains("> - 模板版本：TPL-v1.0")
                .contains("> - 导出时间：20")
                .contains("> - 内容 SHA-256：")
                .doesNotContain("登录失败是否锁定账号", "建议补充登录超时的异常分支", "缺少登录超时的处理分支",
                        "authorPrivateNotes", "clarificationHistory");
        assertThat(get("/api/workflows/" + workflowId + "/export/prd").body()).isEqualTo(prd.body());

        HttpResponse<String> summary = get("/api/workflows/" + workflowId + "/export/review-summary");
        assertThat(summary.statusCode()).isEqualTo(200);
        assertThat(summary.headers().firstValue("Content-Type").orElse("")).startsWith("text/markdown");
        assertThat(summary.headers().firstValue("Content-Disposition").orElse(""))
                .contains("PRD-v1.1-review-summary.md");
        assertThat(summary.body())
                .contains("# 评审摘要")
                .contains("> - 导出 PRD 版本：PRD-v1.1")
                .contains("**R-1**（MAJOR / MISSING_EXCEPTION / RESOLVED）")
                .contains("处理结论：已补充超时提示与重试规则")
                .contains("无用户决策。");
    }

    @Test
    void exportDownloadRequiresCompletedExport() throws Exception {
        UUID workflowId = runToAcceptanceReady();

        HttpResponse<String> before = get("/api/workflows/" + workflowId + "/export/prd");
        assertThat(before.statusCode()).isEqualTo(409);
        assertThat(json(before).get("code").asText()).isEqualTo("PRECONDITION_FAILED");
        assertThat(get("/api/workflows/" + workflowId + "/export/review-summary").statusCode()).isEqualTo(409);

        assertThat(export(workflowId).statusCode()).isEqualTo(200);
        assertThat(get("/api/workflows/" + workflowId + "/export/review-summary").statusCode()).isEqualTo(200);

        HttpResponse<String> unknown = get("/api/workflows/" + UUID.randomUUID() + "/export/prd");
        assertThat(unknown.statusCode()).isEqualTo(404);
        assertThat(json(unknown).get("code").asText()).isEqualTo("NOT_FOUND");
    }

    @Test
    void clarificationsExposeQuestionsAndAnswers() throws Exception {
        UUID workflowId = createAndDrain();
        HttpResponse<String> asked = get("/api/workflows/" + workflowId + "/clarifications");
        assertThat(asked.statusCode()).isEqualTo(200);
        JsonNode questions = json(asked);
        assertThat(questions).hasSize(1);
        JsonNode question = questions.get(0);
        assertThat(question.get("questionId").asText()).isEqualTo("Q-1");
        assertThat(question.get("question").asText()).isEqualTo("登录失败是否锁定账号？");
        assertThat(question.get("options")).hasSize(2);
        assertThat(question.get("recommendation").asText()).isEqualTo("锁定 15 分钟");
        assertThat(question.get("allowsUndecided").asBoolean()).isTrue();
        assertThat(question.get("answered").asBoolean()).isFalse();
        assertThat(question.get("answer").isNull()).isTrue();
        String exchangeId = question.get("exchangeId").asText();

        HttpResponse<String> answered = post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER");
        assertThat(answered.statusCode()).isEqualTo(200);
        JsonNode after = json(get("/api/workflows/" + workflowId + "/clarifications"));
        assertThat(after.get(0).get("answered").asBoolean()).isTrue();
        assertThat(after.get(0).get("answer").asText()).isEqualTo("锁定 15 分钟");
        assertThat(after.get(0).get("answeredBy").asText()).isEqualTo(MEMBER_ID);
        assertThat(after.get(0).get("answeredAt").isNull()).isFalse();
    }

    @Test
    void artifactCanBeQueriedByVersionAndFindingsIncludeClosedHistory() throws Exception {
        UUID workflowId = runToAcceptanceReady();

        HttpResponse<String> latest = get("/api/workflows/" + workflowId + "/artifacts/PRD");
        assertThat(latest.statusCode()).isEqualTo(200);
        JsonNode artifact = json(latest);
        assertThat(artifact.get("revisions")).hasSize(2);
        assertThat(artifact.get("revisions").get(0).get("version").asText()).isEqualTo("PRD-v1.0");

        HttpResponse<String> first = get("/api/workflows/" + workflowId + "/artifacts/PRD?version=PRD-v1.0");
        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(json(first).get("latestContent").asText()).contains("# 示例产品 PRD");
        assertThat(json(first).get("revisions")).hasSize(2);

        HttpResponse<String> missing = get("/api/workflows/" + workflowId + "/artifacts/PRD?version=PRD-v9.9");
        assertThat(missing.statusCode()).isEqualTo(404);
        assertThat(json(missing).get("code").asText()).isEqualTo("NOT_FOUND");

        HttpResponse<String> wrongType = get("/api/workflows/" + workflowId + "/artifacts/PRD?version=REQ-v1.0");
        assertThat(wrongType.statusCode()).isEqualTo(400);
        assertThat(json(wrongType).get("code").asText()).isEqualTo("INVALID_REQUEST");

        assertThat(json(get("/api/workflows/" + workflowId + "/findings"))).isEmpty();
        JsonNode allFindings = json(get("/api/workflows/" + workflowId + "/findings?includeClosed=true"));
        assertThat(allFindings).hasSize(1);
        assertThat(allFindings.get(0).get("findingId").asText()).isEqualTo("R-1");
        assertThat(allFindings.get(0).get("prdVersion").asText()).isEqualTo("PRD-v1.0");
        assertThat(allFindings.get(0).get("status").asText()).isEqualTo("RESOLVED");
        assertThat(allFindings.get(0).get("severity").asText()).isEqualTo("MAJOR");
    }

    @Test
    void aiSupportBeansAreAbsentWhenDisabledByDefault() throws Exception {
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.model.StructuredModelService.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.knowledge.KnowledgeIngestionService.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.knowledge.KnowledgeRetrievalService.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.tools.ReadOnlyToolGateway.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.tools.McpJsonRpcHandler.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.tools.McpController.class)).isEmpty();

        HttpResponse<String> mcp = post(
                "/mcp",
                "{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}",
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(mcp.statusCode()).isEqualTo(404);
    }

    @Test
    void handoffImportIsUnavailableWhenWorkBuddyDisabled() throws Exception {
        HttpResponse<String> response = post(
                "/api/handoffs/handoff-x/import",
                "{\"payload\":\"{\\\"mode\\\":\\\"X\\\"}\"}",
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(json(response).get("code").asText()).isEqualTo("PRECONDITION_FAILED");
    }

    @Test
    void duplicateCommandDoesNotAdvanceWorkflowTwice() throws Exception {
        UUID workflowId = createAndDrain();
        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        String body = """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId));

        HttpResponse<String> first = post(
                "/api/workflows/" + workflowId + "/clarifications/answers", body, MEMBER_ID, "PROJECT_MEMBER");
        long eventsAfterFirst = eventCount(workflowId);
        HttpResponse<String> replay = post(
                "/api/workflows/" + workflowId + "/clarifications/answers", body, MEMBER_ID, "PROJECT_MEMBER");

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(replay.statusCode()).isEqualTo(200);
        assertThat(eventCount(workflowId)).isEqualTo(eventsAfterFirst);
        assertThat(version(workflowId)).isEqualTo(statePort.workflow(workflowId).orElseThrow().version());

        drain();
        assertThat(state(workflowId)).isEqualTo("WAITING_BASELINE_CONFIRM");
    }

    @Test
    void staleVersionIsRejected() throws Exception {
        UUID workflowId = createAndDrain();
        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER");
        drain();
        assertThat(state(workflowId)).isEqualTo("WAITING_BASELINE_CONFIRM");

        HttpResponse<String> response = post(
                "/api/workflows/" + workflowId + "/baseline/confirmations",
                """
                {"idempotencyKey":"confirm-stale","expectedVersion":%d}
                """.formatted(version(workflowId) - 1),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");

        assertThat(response.statusCode()).isEqualTo(409);
        assertThat(json(response).get("code").asText()).isEqualTo("VERSION_CONFLICT");
        assertThat(state(workflowId)).isEqualTo("WAITING_BASELINE_CONFIRM");
    }

    @Test
    void missingIdentityAndUnknownActorAreRejected() throws Exception {
        String body = """
                {"templateVersion":"%s","rawRequirement":"原始需求","idempotencyKey":"start-x"}
                """.formatted(template.version());

        HttpResponse<String> anonymous = post(
                "/api/projects/" + PROJECT_ID + "/workflows", body, null, null);
        HttpResponse<String> outsider = post(
                "/api/projects/" + PROJECT_ID + "/workflows", body, "outsider-1", "PROJECT_MEMBER");

        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).get("code").asText()).isEqualTo("UNAUTHORIZED");
        assertThat(outsider.statusCode()).isEqualTo(403);
        assertThat(json(outsider).get("code").asText()).isEqualTo("PERMISSION_DENIED");
    }

    @Test
    void eventsCanBeFetchedBySequenceAndStreamedOverSse() throws Exception {
        UUID workflowId = createAndDrain();

        HttpResponse<String> events = get("/api/workflows/" + workflowId + "/events?afterSequence=0");
        assertThat(events.statusCode()).isEqualTo(200);
        JsonNode fetched = json(events);
        assertThat(fetched).isNotEmpty();
        long firstSequence = fetched.get(0).get("sequence").asLong();
        HttpResponse<String> after = get("/api/workflows/" + workflowId + "/events?afterSequence=" + firstSequence);
        assertThat(json(after)).isNotEmpty();

        HttpRequest streamRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/workflows/" + workflowId + "/stream?afterSequence=0"))
                .GET()
                .build();
        HttpResponse<InputStream> stream = client.send(streamRequest, HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream.body(), StandardCharsets.UTF_8))) {
            assertThat(stream.statusCode()).isEqualTo(200);
            assertThat(stream.headers().firstValue("Content-Type").orElse("")).startsWith("text/event-stream");
            StringBuilder head = new StringBuilder();
            for (int line = 0; line < 4; line++) {
                String text = reader.readLine();
                if (text == null) {
                    break;
                }
                head.append(text).append('\n');
            }
            assertThat(head.toString()).contains("id:").contains("event:workflow-event");
        }
    }

    @Test
    void streamResumesFromLastEventIdHeaderWhenProvided() throws Exception {
        UUID workflowId = createAndDrain();
        JsonNode fetched = json(get("/api/workflows/" + workflowId + "/events?afterSequence=0"));
        assertThat(fetched.size()).isGreaterThanOrEqualTo(2);
        long first = fetched.get(0).get("sequence").asLong();
        long second = fetched.get(1).get("sequence").asLong();

        HttpRequest streamRequest = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/api/workflows/" + workflowId + "/stream?afterSequence=0"))
                .header("Last-Event-ID", String.valueOf(first))
                .GET()
                .build();
        HttpResponse<InputStream> stream = client.send(streamRequest, HttpResponse.BodyHandlers.ofInputStream());
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(stream.body(), StandardCharsets.UTF_8))) {
            assertThat(stream.statusCode()).isEqualTo(200);
            String idLine = reader.readLine();
            assertThat(idLine).startsWith("id:");
            assertThat(idLine.substring(3).trim()).isEqualTo(String.valueOf(second));
        }
    }

    @Test
    void auditEndpointRequiresDecisionMakerAndReturnsHighPrivilegeActions() throws Exception {
        UUID workflowId = runToAcceptanceReady();
        assertThat(export(workflowId).statusCode()).isEqualTo(200);

        HttpResponse<String> ownerView = getWithActor(
                "/api/projects/" + PROJECT_ID + "/audit", OWNER_ID, "PRODUCT_DECISION_MAKER");
        assertThat(ownerView.statusCode()).isEqualTo(200);
        JsonNode entries = json(ownerView);
        assertThat(entries.findValuesAsText("action")).containsExactly("CONFIRM_BASELINE", "EXPORT_PRD");
        assertThat(entries.get(0).get("actorId").asText()).isEqualTo(OWNER_ID);
        assertThat(entries.get(0).get("actorRole").asText()).isEqualTo("PRODUCT_DECISION_MAKER");
        assertThat(entries.get(0).get("workflowId").asText()).isEqualTo(workflowId.toString());
        assertThat(entries.get(0).get("idempotencyKey").asText()).isEqualTo("confirm-1");
        assertThat(entries.get(1).get("resourceVersion").asText()).isEqualTo("PRD-v1.1");
        assertThat(entries.get(1).get("occurredAt").isNull()).isFalse();

        HttpResponse<String> memberView = getWithActor(
                "/api/projects/" + PROJECT_ID + "/audit", MEMBER_ID, "PROJECT_MEMBER");
        assertThat(memberView.statusCode()).isEqualTo(403);
        assertThat(json(memberView).get("code").asText()).isEqualTo("PERMISSION_DENIED");

        HttpResponse<String> anonymous = get("/api/projects/" + PROJECT_ID + "/audit");
        assertThat(anonymous.statusCode()).isEqualTo(401);
        assertThat(json(anonymous).get("code").asText()).isEqualTo("UNAUTHORIZED");
    }

    @Test
    void expiredWorkerLeaseIsRecoveredWithoutDuplicateArtifactsOrEvents() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"%s","rawRequirement":"原始需求","idempotencyKey":"start-1"}
                """.formatted(template.version()),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(created.statusCode()).isEqualTo(201);
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());
        assertThat(state(workflowId)).isEqualTo("REQUIREMENT_CLARIFYING");

        // 模拟 Worker 领取任务后进程崩溃：任务停留在 CLAIMED 且租约未到期
        var claimed = outboxRepository.claimNext(
                "crashed-worker", CLOCK.instant().plusSeconds(1), Duration.ofMinutes(5));
        assertThat(claimed).isPresent();
        OutboxWorker earlyWorker = new OutboxWorker(
                outboxRepository, outboxHandlers, Duration.ofMinutes(5), CLOCK);
        assertThat(earlyWorker.processNext("worker-early")).isEmpty();
        assertThat(state(workflowId)).isEqualTo("REQUIREMENT_CLARIFYING");

        // 新 Worker 在租约过期后接管同一任务，幂等处理且不产生重复产物
        OutboxWorker recoveredWorker = new OutboxWorker(
                outboxRepository, outboxHandlers, Duration.ofMinutes(5),
                Clock.fixed(NOW.plusSeconds(302), ZoneOffset.UTC));
        assertThat(recoveredWorker.processNext("worker-recovered")).isPresent();
        drainWith(recoveredWorker);
        assertThat(state(workflowId)).isEqualTo("WAITING_USER_CLARIFICATION");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status || ':' || claimed_by || ':' || attempts FROM throughline.outbox_event WHERE event_id = ?",
                String.class, claimed.get().eventId())).isEqualTo("PROCESSED:worker-recovered:2");

        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        assertThat(post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER").statusCode()).isEqualTo(200);
        drainWith(recoveredWorker);
        assertThat(post(
                "/api/workflows/" + workflowId + "/baseline/confirmations",
                """
                {"idempotencyKey":"confirm-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER").statusCode()).isEqualTo(200);
        drainWith(recoveredWorker);
        assertThat(state(workflowId)).isEqualTo("ACCEPTANCE_READY");
        assertThat(post(
                "/api/workflows/" + workflowId + "/export",
                """
                {"idempotencyKey":"export-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER").statusCode()).isEqualTo(200);
        assertThat(state(workflowId)).isEqualTo("EXPORTED");

        JsonNode prdArtifact = json(get("/api/workflows/" + workflowId + "/artifacts/PRD"));
        assertThat(prdArtifact.get("revisions").findValuesAsText("version"))
                .containsExactly("PRD-v1.0", "PRD-v1.1");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.outbox_event WHERE status <> 'PROCESSED'", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(DISTINCT sequence) FROM throughline.workflow_event WHERE workflow_id = ?",
                Integer.class, workflowId)).isEqualTo((int) jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.workflow_event WHERE workflow_id = ?", Integer.class, workflowId));
        assertThat(auditLogRepository.findByProject(PROJECT_ID))
                .extracting(io.throughline.application.security.AuditEntry::action)
                .containsExactly("CONFIRM_BASELINE", "EXPORT_PRD");
    }

    @Test
    void unknownWorkflowReturnsNotFound() throws Exception {
        HttpResponse<String> response = get("/api/workflows/" + UUID.randomUUID());

        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(json(response).get("code").asText()).isEqualTo("NOT_FOUND");
    }

    private UUID runToAcceptanceReady() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"%s","rawRequirement":"原始需求","idempotencyKey":"start-1"}
                """.formatted(template.version()),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(created.statusCode()).isEqualTo(201);
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());
        drain();
        String exchangeId = jdbcTemplate.queryForObject(
                "SELECT exchange_id FROM throughline.clarification_exchange LIMIT 1", String.class);
        HttpResponse<String> answered = post(
                "/api/workflows/" + workflowId + "/clarifications/answers",
                """
                {"answers":{"%s":"锁定 15 分钟"},"idempotencyKey":"answer-1","expectedVersion":%d}
                """.formatted(exchangeId, version(workflowId)),
                MEMBER_ID,
                "PROJECT_MEMBER");
        assertThat(answered.statusCode()).isEqualTo(200);
        drain();
        HttpResponse<String> confirmed = post(
                "/api/workflows/" + workflowId + "/baseline/confirmations",
                """
                {"idempotencyKey":"confirm-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        assertThat(confirmed.statusCode()).isEqualTo(200);
        drain();
        assertThat(state(workflowId)).isEqualTo("ACCEPTANCE_READY");
        return workflowId;
    }

    private HttpResponse<String> export(UUID workflowId) throws Exception {
        return post(
                "/api/workflows/" + workflowId + "/export",
                """
                {"idempotencyKey":"export-1","expectedVersion":%d}
                """.formatted(version(workflowId)),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
    }

    private UUID createAndDrain() throws Exception {
        HttpResponse<String> created = post(
                "/api/projects/" + PROJECT_ID + "/workflows",
                """
                {"templateVersion":"%s","rawRequirement":"原始需求","idempotencyKey":"start-1"}
                """.formatted(template.version()),
                OWNER_ID,
                "PRODUCT_DECISION_MAKER");
        UUID workflowId = UUID.fromString(json(created).get("workflowId").asText());
        drain();
        return workflowId;
    }

    private void drain() {
        drainWith(worker);
    }

    private void drainWith(OutboxWorker targetWorker) {
        for (int attempt = 0; attempt < 50; attempt++) {
            if (targetWorker.processNext("worker-1").isEmpty()) {
                return;
            }
        }
        throw new IllegalStateException("后台任务未收敛");
    }

    private String state(UUID workflowId) throws Exception {
        return json(get("/api/workflows/" + workflowId)).get("state").asText();
    }

    private long version(UUID workflowId) {
        return statePort.workflow(workflowId).orElseThrow().version();
    }

    private long eventCount(UUID workflowId) {
        return jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.workflow_event WHERE workflow_id = ?", Long.class, workflowId);
    }

    private HttpResponse<String> post(String path, String body, String actorId, String role) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (actorId != null) {
            builder.header("X-Actor-Id", actorId).header("X-Actor-Role", role);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> getWithActor(String path, String actorId, String role) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + path))
                .header("X-Actor-Id", actorId)
                .header("X-Actor-Role", role)
                .GET()
                .build();
        return client.send(request, HttpResponse.BodyHandlers.ofString());
    }

    private static JsonNode json(HttpResponse<String> response) throws IOException {
        return MAPPER.readTree(response.body());
    }

    private static EmbeddedPostgres startPostgres() {
        try {
            return EmbeddedPostgres.start();
        } catch (IOException e) {
            throw new UncheckedIOException("无法启动 embedded-postgres", e);
        }
    }
}
