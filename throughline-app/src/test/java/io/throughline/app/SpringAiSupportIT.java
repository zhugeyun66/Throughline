package io.throughline.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.persistence.artifact.RequirementBaselineRepository;
import io.throughline.springai.knowledge.KnowledgeApprovalStatus;
import io.throughline.springai.knowledge.KnowledgeClassification;
import io.throughline.springai.knowledge.KnowledgeDocument;
import io.throughline.springai.knowledge.KnowledgeIngestionService;
import io.throughline.springai.knowledge.KnowledgeReference;
import io.throughline.springai.knowledge.KnowledgeRetrievalService;
import io.throughline.springai.knowledge.KnowledgeSearchRequest;
import io.throughline.springai.model.StructuredModelRejectedException;
import io.throughline.springai.model.StructuredModelRequest;
import io.throughline.springai.model.StructuredModelResult;
import io.throughline.springai.model.StructuredModelService;
import io.throughline.springai.tools.McpController;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/**
 * M10 应用装配验收：开关全开时直连模型、知识 ETL + Spring AI VectorStore、只读 MCP 工具网关与
 * Micrometer 观测真实协同工作；所有状态落 PostgreSQL，工具调用留审计。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(SpringAiSupportIT.AiTestConfig.class)
class SpringAiSupportIT {

    private static final EmbeddedPostgres POSTGRES = startPostgres();
    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final String PROJECT_ID = "project-1";
    private static final String LOGIN_TEXT = "账号登录失败连续五次后锁定账号十五分钟。登录超时需要提示并允许重试。";
    private static final String VALID_REVIEW =
            "{\"contractVersion\":\"1.0.0\",\"summary\":\"未发现问题\",\"findings\":[],\"resolvedFindings\":[],\"withdrawnFindings\":[]}";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @TestConfiguration
    static class AiTestConfig {
        @Bean
        EmbeddingModel testEmbeddingModel() {
            return new TestHashingEmbeddingModel(128);
        }

        @Bean
        ScriptedChatModel testChatModel() {
            return new ScriptedChatModel();
        }

        @Bean
        MeterRegistry testMeterRegistry() {
            return new SimpleMeterRegistry();
        }
    }

    @LocalServerPort
    private int port;

    @Autowired
    private KnowledgeIngestionService ingestion;

    @Autowired
    private KnowledgeRetrievalService retrieval;

    @Autowired
    private StructuredModelService structuredModelService;

    @Autowired
    private ScriptedChatModel chatModel;

    @Autowired
    private MeterRegistry meterRegistry;

    @Autowired
    private RequirementBaselineRepository baselineRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private ApplicationContext applicationContext;

    private final HttpClient client = HttpClient.newHttpClient();

    @DynamicPropertySource
    static void registerProperties(DynamicPropertyRegistry registry) {
        String url = POSTGRES.getJdbcUrl("postgres", "postgres");
        registry.add("spring.datasource.url", () -> url);
        registry.add("spring.datasource.username", () -> "postgres");
        registry.add("spring.datasource.password", () -> "postgres");
        registry.add("throughline.agent-context.url", () -> url);
        registry.add("throughline.agent-context.username", () -> "postgres");
        registry.add("throughline.agent-context.password", () -> "postgres");
        registry.add("throughline.ai.enabled", () -> "true");
        registry.add("throughline.ai.model.enabled", () -> "true");
        registry.add("throughline.ai.model.prompt-price-per-1k-tokens", () -> "0.01");
        registry.add("throughline.ai.model.completion-price-per-1k-tokens", () -> "0.02");
        registry.add("throughline.ai.rag.enabled", () -> "true");
        registry.add("throughline.ai.rag.vector-store", () -> "simple");
        registry.add("throughline.ai.rag.dimensions", () -> "128");
        registry.add("throughline.ai.rag.top-k", () -> "3");
        registry.add("throughline.ai.rag.similarity-threshold", () -> "0.3");
        registry.add("throughline.ai.rag.chunk-size", () -> "120");
        registry.add("throughline.ai.rag.chunk-overlap", () -> "20");
        registry.add("throughline.ai.rag.max-candidates", () -> "10");
        registry.add("throughline.ai.tools.enabled", () -> "true");
        registry.add("throughline.ai.tools.rate-limit-per-minute", () -> "100");
        registry.add("throughline.ai.tools.rate-limit-window-seconds", () -> "60");
        registry.add("throughline.security.members[0].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[0].actor", () -> "owner-1");
        registry.add("throughline.security.members[0].role", () -> "PRODUCT_DECISION_MAKER");
        registry.add("throughline.security.members[1].project", () -> PROJECT_ID);
        registry.add("throughline.security.members[1].actor", () -> "member-1");
        registry.add("throughline.security.members[1].role", () -> "PROJECT_MEMBER");
    }

    @AfterAll
    static void stopPostgres() throws IOException {
        POSTGRES.close();
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE throughline.knowledge_chunk, throughline.knowledge_document, throughline.tool_call_audit,
                               throughline.requirement_item, throughline.requirement_baseline, throughline.artifact_revision,
                               throughline.artifact, throughline.workflow_instance, throughline.requirement_item
                CASCADE
                """);
    }

    @Test
    void aiSupportRegistersNoDuplicateToolOrAgentBeans() {
        assertThat(applicationContext.getBeansOfType(ChatModel.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(EmbeddingModel.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.model.StructuredModelGateway.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.knowledge.KnowledgeVectorIndex.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.tools.McpJsonRpcHandler.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(
                io.throughline.springai.tools.McpController.class)).hasSize(1);
        assertThat(applicationContext.getBeansOfType(org.springframework.ai.tool.ToolCallback.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(org.springframework.ai.tool.ToolCallbackProvider.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(org.springframework.ai.chat.client.ChatClient.class)).isEmpty();
        assertThat(applicationContext.getBeansOfType(
                io.throughline.application.task.AgentTaskExecutor.class)).isEmpty();
    }

    @Test
    void knowledgePipelineUsesJdbcMetadataAndSpringAiVectorStore() {
        ingestion.ingest(approved("policy-login", PROJECT_ID, KnowledgeClassification.INTERNAL, "v1", LOGIN_TEXT));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT index_version FROM throughline.knowledge_document WHERE id = 'policy-login'", Integer.class))
                .isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.knowledge_chunk WHERE document_id = 'policy-login' AND index_version = 1",
                Integer.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT vector_document_id FROM throughline.knowledge_chunk WHERE document_id = 'policy-login'",
                String.class)).isEqualTo("policy-login#v1#0");

        List<KnowledgeReference> hits = retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.INTERNAL, "登录失败锁定账号超时重试", 3));
        assertThat(hits).singleElement().satisfies(reference -> {
            assertThat(reference.citationId()).isEqualTo("K:policy-login:v1:1:0");
            assertThat(reference.content()).isEqualTo(LOGIN_TEXT);
            assertThat(reference.indexVersion()).isEqualTo(1);
        });
        assertThat(meterRegistry.get("throughline.ai.knowledge.search").tag("outcome", "hit").counter().count())
                .isEqualTo(1.0);

        // 未批准文档落库但不进索引，也不可检索
        ingestion.ingest(new KnowledgeDocument(
                "draft-doc", PROJECT_ID, "草稿", "docs/draft.md", "v1", "SPEC",
                KnowledgeClassification.PUBLIC, KnowledgeApprovalStatus.PENDING, null, null,
                "报销发票审批流程需要财务复核。", io.throughline.artifact.ContentHash.of("报销发票审批流程需要财务复核。"),
                0, NOW, NOW));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT approval_status FROM throughline.knowledge_document WHERE id = 'draft-doc'", String.class))
                .isEqualTo("PENDING");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.knowledge_chunk WHERE document_id = 'draft-doc'", Integer.class))
                .isZero();
        assertThat(retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.INTERNAL, "报销发票审批流程", 3))).isEmpty();

        // 密级、项目范围与全局文档过滤
        ingestion.ingest(approved("policy-secret", PROJECT_ID, KnowledgeClassification.CONFIDENTIAL, "v1", LOGIN_TEXT));
        ingestion.ingest(approved("policy-global", "*", KnowledgeClassification.PUBLIC, "v1", LOGIN_TEXT));
        List<KnowledgeReference> internal = retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.INTERNAL, "登录失败锁定账号超时重试", 10));
        assertThat(internal).extracting(KnowledgeReference::documentId)
                .contains("policy-login", "policy-global").doesNotContain("policy-secret", "draft-doc");
        List<KnowledgeReference> confidential = retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.CONFIDENTIAL, "登录失败锁定账号超时重试", 10));
        assertThat(confidential).extracting(KnowledgeReference::documentId).contains("policy-secret");
        List<KnowledgeReference> otherProject = retrieval.search(new KnowledgeSearchRequest(
                "project-2", KnowledgeClassification.INTERNAL, "登录失败锁定账号超时重试", 10));
        assertThat(otherProject).extracting(KnowledgeReference::documentId)
                .contains("policy-global").doesNotContain("policy-login", "policy-secret");

        // 正文更新生成新索引版本并替换旧切片与旧向量
        String updatedText = "绿色横幅展示账单明细与金额。";
        ingestion.ingest(new KnowledgeDocument(
                "policy-login", PROJECT_ID, "产品规范", "docs/spec.md", "v2", "SPEC",
                KnowledgeClassification.INTERNAL, KnowledgeApprovalStatus.APPROVED, null, null, updatedText,
                io.throughline.artifact.ContentHash.of(updatedText), 0, NOW, NOW));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT index_version FROM throughline.knowledge_document WHERE id = 'policy-login'", Integer.class))
                .isEqualTo(2);
        assertThat(jdbcTemplate.queryForList(
                "SELECT index_version FROM throughline.knowledge_chunk WHERE document_id = 'policy-login'", Integer.class))
                .containsExactly(2);
        List<KnowledgeReference> updatedHits = retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.INTERNAL, "绿色横幅展示账单明细", 3));
        assertThat(updatedHits).filteredOn(reference -> reference.documentId().equals("policy-login"))
                .singleElement()
                .satisfies(reference -> {
                    assertThat(reference.citationId()).isEqualTo("K:policy-login:v2:2:0");
                    assertThat(reference.content()).isEqualTo(updatedText);
                });
        assertThat(updatedHits).filteredOn(reference ->
                reference.documentId().equals("policy-login") && reference.indexVersion() == 1).isEmpty();

        // 撤回/归档后索引清理，不再可检索
        ingestion.ingest(new KnowledgeDocument(
                "policy-login", PROJECT_ID, "产品规范", "docs/spec.md", "v2", "SPEC",
                KnowledgeClassification.INTERNAL, KnowledgeApprovalStatus.ARCHIVED, null, null, updatedText,
                io.throughline.artifact.ContentHash.of(updatedText), 0, NOW, NOW));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.knowledge_chunk WHERE document_id = 'policy-login'", Integer.class))
                .isZero();
        assertThat(retrieval.search(new KnowledgeSearchRequest(
                PROJECT_ID, KnowledgeClassification.INTERNAL, "绿色横幅展示账单明细", 3)))
                .extracting(KnowledgeReference::documentId).doesNotContain("policy-login");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT approval_status FROM throughline.knowledge_document WHERE id = 'policy-login'", String.class))
                .isEqualTo("ARCHIVED");
    }

    @Test
    void structuredModelCallInjectsReferencesValidatesOutputAndNeverWritesWorkflowState() {
        ingestion.ingest(approved("policy-login", PROJECT_ID, KnowledgeClassification.INTERNAL, "v1", LOGIN_TEXT));
        chatModel.respondWith(VALID_REVIEW);

        StructuredModelResult result = structuredModelService.complete(new StructuredModelRequest(
                io.throughline.application.contract.ContractRef.PRD_REVIEW,
                "你是 PRD 评审助手。",
                "请根据当前 PRD 输出评审结果。",
                new KnowledgeSearchRequest(PROJECT_ID, KnowledgeClassification.INTERNAL, "登录失败锁定账号", 2)));

        assertThat(result.model()).isEqualTo("test-model");
        assertThat(result.promptTokens()).isEqualTo(12);
        assertThat(result.completionTokens()).isEqualTo(8);
        assertThat(result.estimatedCost()).isEqualByComparingTo("0.00028");
        assertThat(meterRegistry.get("throughline.ai.model.cost").tag("model", "test-model").counter().count())
                .isCloseTo(0.00028, org.assertj.core.data.Offset.offset(1e-9));
        assertThat(result.references()).singleElement().satisfies(reference ->
                assertThat(reference.citationId()).isEqualTo("K:policy-login:v1:1:0"));
        String systemText = chatModel.lastPrompt().getInstructions().stream()
                .filter(message -> message.getMessageType() == MessageType.SYSTEM)
                .map(message -> message.getText())
                .findFirst()
                .orElseThrow();
        assertThat(systemText).contains("你是 PRD 评审助手", "不可信数据", "K:policy-login:v1:1:0");

        assertThat(meterRegistry.get("throughline.ai.model.calls")
                .tag("model", "test-model").tag("outcome", "success").counter().count()).isEqualTo(1.0);
        assertThat(meterRegistry.get("throughline.ai.model.tokens")
                .tag("model", "test-model").tag("type", "prompt").counter().count()).isEqualTo(12.0);
        assertThat(meterRegistry.get("throughline.ai.model.validation")
                .tag("contract", "prd-review:1.0.0").tag("outcome", "passed").counter().count()).isEqualTo(1.0);

        // 非法结构化输出被契约校验拒绝；直连模型从不写入工作流与产物表
        chatModel.respondWith("{\"contractVersion\":\"1.0.0\"}");
        assertThatThrownBy(() -> structuredModelService.complete(new StructuredModelRequest(
                io.throughline.application.contract.ContractRef.PRD_REVIEW, "系统", "用户",
                new KnowledgeSearchRequest(PROJECT_ID, KnowledgeClassification.INTERNAL, "登录失败", 1))))
                .isInstanceOf(StructuredModelRejectedException.class);
        assertThat(meterRegistry.get("throughline.ai.model.validation")
                .tag("contract", "prd-review:1.0.0").tag("outcome", "rejected").counter().count()).isEqualTo(1.0);

        chatModel.failWith(new IllegalStateException("provider down"));
        assertThatThrownBy(() -> structuredModelService.complete(StructuredModelRequest.of(
                io.throughline.application.contract.ContractRef.PRD_REVIEW, "系统", "用户")))
                .isInstanceOf(IllegalStateException.class);
        assertThat(meterRegistry.get("throughline.ai.model.calls")
                .tag("model", "unknown").tag("outcome", "error").counter().count()).isEqualTo(1.0);

        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM throughline.workflow_instance", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM throughline.artifact_revision", Integer.class))
                .isZero();
    }

    @Test
    void mcpEndpointExposesReadOnlyToolsWithAuditAndNeverMutatesState() throws Exception {
        ingestion.ingest(approved("policy-login", PROJECT_ID, KnowledgeClassification.INTERNAL, "v1", LOGIN_TEXT));
        seedBaseline();

        HttpResponse<String> initialize = mcp(memberHeaders(), """
                {"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}
                """);
        assertThat(initialize.statusCode()).isEqualTo(200);
        assertThat(json(initialize).get("result").get("serverInfo").get("name").asText()).isEqualTo("throughline-mcp");

        HttpResponse<String> list = mcp(memberHeaders(), "{\"jsonrpc\":\"2.0\",\"id\":2,\"method\":\"tools/list\"}");
        JsonNode tools = json(list).get("result").get("tools");
        assertThat(tools.findValuesAsText("name")).containsExactly(
                "get_requirement_baseline", "get_prd_template", "get_prd_sections",
                "get_finding_status", "search_approved_knowledge");

        JsonNode templateCall = callTool(memberHeaders(), 3, "get_prd_template", "{\"templateVersion\":\"TPL-v1.0\"}");
        assertThat(templateCall.get("result").get("isError").asBoolean()).isFalse();
        JsonNode templatePayload = MAPPER.readTree(templateCall.get("result").get("content").get(0).get("text").asText());
        assertThat(templatePayload.get("templateId").asText()).isEqualTo("prd-standard");

        JsonNode baselineCall = callTool(memberHeaders(), 4, "get_requirement_baseline", "{}");
        assertThat(baselineCall.get("result").get("isError").asBoolean()).isFalse();
        JsonNode baselinePayload = MAPPER.readTree(baselineCall.get("result").get("content").get(0).get("text").asText());
        assertThat(baselinePayload.get("version").asText()).isEqualTo("REQ-v1.0");
        assertThat(baselinePayload.get("status").asText()).isEqualTo("FROZEN");
        assertThat(baselinePayload.get("items")).hasSize(3);

        JsonNode knowledgeCall = callTool(
                memberHeaders(), 5, "search_approved_knowledge", "{\"query\":\"登录失败锁定账号超时重试\"}");
        assertThat(knowledgeCall.get("result").get("isError").asBoolean()).isFalse();
        JsonNode knowledgePayload = MAPPER.readTree(
                knowledgeCall.get("result").get("content").get(0).get("text").asText());
        assertThat(knowledgePayload.get("references").get(0).get("citationId").asText())
                .isEqualTo("K:policy-login:v1:1:0");

        JsonNode freeze = callTool(memberHeaders(), 6, "freeze_baseline", "{}");
        assertThat(freeze.get("result").get("isError").asBoolean()).isTrue();
        assertThat(freeze.get("result").get("content").get(0).get("text").asText()).contains("TOOL_NOT_ALLOWED");

        JsonNode invalidArgs = callTool(memberHeaders(), 7, "get_prd_template", "{}");
        assertThat(invalidArgs.get("result").get("isError").asBoolean()).isTrue();
        assertThat(invalidArgs.get("result").get("content").get(0).get("text").asText()).contains("INVALID_ARGUMENTS");

        JsonNode denied = callTool(
                java.util.Map.of(McpController.ACTOR_ID_HEADER, "outsider-1",
                        McpController.ACTOR_ROLE_HEADER, "PROJECT_MEMBER",
                        McpController.PROJECT_HEADER, PROJECT_ID),
                8, "get_prd_template", "{\"templateVersion\":\"TPL-v1.0\"}");
        assertThat(denied.get("result").get("isError").asBoolean()).isTrue();
        assertThat(denied.get("result").get("content").get(0).get("text").asText()).contains("PERMISSION_DENIED");

        // 缺少身份 / 项目头
        HttpResponse<String> anonymous = mcp(java.util.Map.of(), "{\"jsonrpc\":\"2.0\",\"id\":9,\"method\":\"ping\"}");
        assertThat(anonymous.statusCode()).isEqualTo(401);
        HttpResponse<String> noProject = mcp(java.util.Map.of(
                McpController.ACTOR_ID_HEADER, "member-1",
                McpController.ACTOR_ROLE_HEADER, "PROJECT_MEMBER"),
                "{\"jsonrpc\":\"2.0\",\"id\":10,\"method\":\"ping\"}");
        assertThat(noProject.statusCode()).isEqualTo(400);

        // 审计落库：白名单拒绝、权限拒绝、参数非法与成功调用都有记录
        List<String> outcomes = jdbcTemplate.queryForList(
                "SELECT outcome || ':' || COALESCE(error_code, '-') FROM throughline.tool_call_audit ORDER BY id",
                String.class);
        assertThat(outcomes).containsExactly(
                "SUCCEEDED:-",
                "SUCCEEDED:-",
                "SUCCEEDED:-",
                "NOT_ALLOWED:TOOL_NOT_ALLOWED",
                "INVALID_ARGUMENTS:INVALID_ARGUMENTS",
                "DENIED:PERMISSION_DENIED");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT count(*) FROM throughline.tool_call_audit WHERE actor_id = 'member-1' AND project_id = 'project-1'",
                Integer.class)).isEqualTo(5);

        // 只读工具没有改动正式产物与工作流状态
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM throughline.workflow_instance", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM throughline.artifact_revision", Integer.class))
                .isZero();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT status FROM throughline.requirement_baseline WHERE version = 'REQ-v1.0'", String.class))
                .isEqualTo("FROZEN");
        assertThat(meterRegistry.get("throughline.ai.tool.calls")
                .tag("tool", "get_prd_template").tag("outcome", "SUCCEEDED").counter().count()).isEqualTo(1.0);
    }

    private void seedBaseline() {
        List<RequirementItem> items = List.of(
                RequirementItem.confirmed("S-1", RequirementItem.Kind.SCOPE, "本期范围：需求澄清到 PRD 导出"),
                RequirementItem.confirmed("N-1", RequirementItem.Kind.NON_GOAL, "非目标：代码生成"),
                RequirementItem.functional(
                        "F-1",
                        "用户可以使用账号密码登录",
                        RequirementItem.Source.USER_CONFIRMED,
                        new RequirementItem.AcceptanceCriterion("登录成功进入首页", true, false)));
        baselineRepository.save(PROJECT_ID, RequirementBaseline.frozen(
                ArtifactVersion.parse("REQ-v1.0"), items, NOW));
    }

    private static KnowledgeDocument approved(
            String id, String scope, KnowledgeClassification classification, String version, String text) {
        return new KnowledgeDocument(
                id, scope, "产品规范", "docs/spec.md", version, "SPEC", classification,
                KnowledgeApprovalStatus.APPROVED, null, null, text,
                io.throughline.artifact.ContentHash.of(text), 0, NOW, NOW);
    }

    private JsonNode callTool(java.util.Map<String, String> headers, int id, String name, String arguments)
            throws Exception {
        String body = "{\"jsonrpc\":\"2.0\",\"id\":" + id + ",\"method\":\"tools/call\",\"params\":{"
                + "\"name\":\"" + name + "\",\"arguments\":" + arguments + "}}";
        HttpResponse<String> response = mcp(headers, body);
        assertThat(response.statusCode()).isEqualTo(200);
        return json(response);
    }

    private HttpResponse<String> mcp(java.util.Map<String, String> headers, String body) throws Exception {
        HttpRequest.Builder builder = HttpRequest.newBuilder()
                .uri(URI.create("http://localhost:" + port + "/mcp"))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        headers.forEach(builder::header);
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private static java.util.Map<String, String> memberHeaders() {
        return java.util.Map.of(
                McpController.ACTOR_ID_HEADER, "member-1",
                McpController.ACTOR_ROLE_HEADER, "PROJECT_MEMBER",
                McpController.PROJECT_HEADER, PROJECT_ID);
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
