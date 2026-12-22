package io.throughline.springai.tools;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import io.throughline.springai.support.ToolTestFixture;
import io.throughline.workflow.ActorRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class ReadOnlyToolGatewayTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    void catalogExposesOnlyReadOnlyWhitelist() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture();
        ReadOnlyToolCatalog catalog = fixture.catalog;

        assertThat(catalog.definitions()).extracting(ToolDefinition::name).containsExactly(
                "get_requirement_baseline",
                "get_prd_template",
                "get_prd_sections",
                "get_finding_status",
                "search_approved_knowledge");
        for (ToolDefinition definition : catalog.definitions()) {
            assertThat(definition.inputSchema().get("additionalProperties").asBoolean()).isFalse();
        }
        List<String> forbidden = List.of(
                "freeze_baseline", "confirm_baseline", "write_prd", "submit_prd", "update_prd",
                "resolve_finding", "approve_scope_addition", "accept_risk");
        for (String name : forbidden) {
            assertThat(catalog.find(name)).isEmpty();
        }
        assertThat(catalog.find("get_prd_template")).isPresent();
        assertThat(catalog.find("unknown_tool")).isEmpty();

        ReadOnlyToolCatalog withoutRag = new ReadOnlyToolCatalog(fixture.state, fixture.templates, null);
        assertThat(withoutRag.definitions()).extracting(ToolDefinition::name)
                .containsExactly("get_requirement_baseline", "get_prd_template", "get_prd_sections", "get_finding_status");
        assertThatThrownBy(() -> new ToolDefinition("BadName", "d", MAPPER.readTree("{}"), (c, a) -> a))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolDefinition("good_name", " ", MAPPER.readTree("{}"), (c, a) -> a))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolDefinition("good_name", "d", MAPPER.readTree("[]"), (c, a) -> a))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolDefinition("good_name", "d", MAPPER.readTree("{}"), null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void baselineToolReturnsLatestFrozenAndSpecificVersions() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        JsonNode latest = fixture.gateway.execute(fixture.member, "get_requirement_baseline", args("{}"));
        assertThat(latest.get("projectId").asText()).isEqualTo("project-1");
        assertThat(latest.get("version").asText()).isEqualTo("REQ-v1.0");
        assertThat(latest.get("status").asText()).isEqualTo("FROZEN");
        assertThat(latest.get("items")).hasSize(3);
        assertThat(latest.get("items").get(2).get("itemId").asText()).isEqualTo("F-1");
        assertThat(latest.get("items").get(2).get("acceptance").get("description").asText()).isEqualTo("登录成功进入首页");
        assertThat(latest.get("items").get(0).get("acceptance").isNull()).isTrue();

        JsonNode specific = fixture.gateway.execute(
                fixture.member, "get_requirement_baseline", args("{\"version\":\"REQ-v1.1\"}"));
        assertThat(specific.get("status").asText()).isEqualTo("CANDIDATE");

        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_requirement_baseline", args("{\"version\":\"REQ-v9.9\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_requirement_baseline", args("{\"version\":\"PRD-v1.0\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        // 参数不能覆盖身份或项目范围（additionalProperties=false）
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_requirement_baseline", args("{\"projectId\":\"project-2\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));

        assertThat(fixture.audits.audits()).hasSize(5);
        ToolCallAudit success = fixture.audits.audits().get(0);
        assertThat(success.toolName()).isEqualTo("get_requirement_baseline");
        assertThat(success.outcome()).isEqualTo("SUCCEEDED");
        assertThat(success.errorCode()).isNull();
        assertThat(success.actorId()).isEqualTo("member-1");
        assertThat(success.projectId()).isEqualTo("project-1");
        assertThat(success.argumentsDigest()).hasSize(64);
        assertThat(success.calledAt()).isEqualTo(ToolTestFixture.NOW);
        assertThat(fixture.audits.audits().get(2).outcome()).isEqualTo("FAILED");
        assertThat(fixture.audits.audits().get(2).errorCode()).isEqualTo("NOT_FOUND");
        assertThat(fixture.audits.audits().get(3).outcome()).isEqualTo("INVALID_ARGUMENTS");
    }

    @Test
    void templateToolReturnsVersionedTemplateAndNeverUsesRetrieval() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        JsonNode template = fixture.gateway.execute(
                fixture.member, "get_prd_template", args("{\"templateVersion\":\"TPL-v1.0\"}"));
        assertThat(template.get("templateId").asText()).isEqualTo("prd-standard");
        assertThat(template.get("version").asText()).isEqualTo("TPL-v1.0");
        assertThat(template.get("sha256").asText()).hasSize(64);
        assertThat(template.get("sections").size()).isEqualTo(13);
        assertThat(template.get("sections").get(0).get("sectionKey").asText()).isEqualTo("document_info");
        assertThat(template.get("sections").get(5).get("requiredFields").size()).isEqualTo(9);
        assertThat(template.get("validationRules").isArray()).isTrue();

        assertThatThrownBy(() -> fixture.gateway.execute(fixture.member, "get_prd_template", args("{}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_prd_template", args("{\"templateVersion\":\"TPL-v9.9\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("NOT_FOUND"));
        assertThat(fixture.observations.knowledgeSearches).isEmpty();
    }

    @Test
    void prdSectionsToolReturnsSectionsCoverageAndFiltering() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        JsonNode result = fixture.gateway.execute(
                fixture.member, "get_prd_sections", args("{\"prdVersion\":\"PRD-v1.0\"}"));
        assertThat(result.get("prdVersion").asText()).isEqualTo("PRD-v1.0");
        assertThat(result.get("sections")).hasSize(2);
        assertThat(result.get("sections").get(0).get("sectionKey").asText()).isEqualTo("functional_requirements");
        assertThat(result.get("sections").get(0).get("body").asText()).contains("F-01 用户登录");
        assertThat(result.get("coverage").get("F-1")).hasSize(2);
        assertThat(result.get("sha256").asText()).hasSize(64);

        JsonNode filtered = fixture.gateway.execute(
                fixture.member, "get_prd_sections", args("{\"prdVersion\":\"PRD-v1.0\",\"sectionKeys\":[\"scope\"]}"));
        assertThat(filtered.get("sections")).hasSize(1);
        assertThat(filtered.get("sections").get(0).get("sectionKey").asText()).isEqualTo("scope");

        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_prd_sections", args("{\"prdVersion\":\"PRD-v1.0\",\"sectionKeys\":[\"missing\"]}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_prd_sections", args("{\"prdVersion\":\"PRD-v9.9\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("NOT_FOUND"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "get_prd_sections", args("{\"prdVersion\":\"REQ-v1.0\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
    }

    @Test
    void findingToolReturnsStatusAndResolutionAcrossVersions() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        JsonNode result = fixture.gateway.execute(
                fixture.member, "get_finding_status", args("{\"findingId\":\"R-1\"}"));
        assertThat(result.get("findings")).hasSize(1);
        JsonNode finding = result.get("findings").get(0);
        assertThat(finding.get("prdVersion").asText()).isEqualTo("PRD-v1.0");
        assertThat(finding.get("status").asText()).isEqualTo("RESOLVED");
        assertThat(finding.get("resolution").asText()).isEqualTo("已补充超时提示与重试规则");
        assertThat(finding.get("severity").asText()).isEqualTo("MAJOR");
        assertThat(finding.get("relatedRequirementIds").get(0).asText()).isEqualTo("F-1");

        JsonNode otherVersion = fixture.gateway.execute(
                fixture.member, "get_finding_status", args("{\"findingId\":\"R-1\",\"prdVersion\":\"PRD-v9.9\"}"));
        assertThat(otherVersion.get("findings")).isEmpty();
        assertThatThrownBy(() -> fixture.gateway.execute(fixture.member, "get_finding_status", args("{}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
    }

    @Test
    void knowledgeToolSearchesApprovedKnowledgeWithinProjectScope() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        JsonNode result = fixture.gateway.execute(
                fixture.member,
                "search_approved_knowledge",
                args("{\"query\":\"登录失败锁定账号超时重试\",\"topK\":3}"));
        assertThat(result.get("note").asText()).contains("参考知识仅作辅助");
        assertThat(result.get("references")).hasSize(1);
        JsonNode reference = result.get("references").get(0);
        assertThat(reference.get("citationId").asText()).isEqualTo("K:doc-1:v1:1:0");
        assertThat(reference.get("documentId").asText()).isEqualTo("doc-1");
        assertThat(reference.get("classification").asText()).isEqualTo("INTERNAL");

        JsonNode miss = fixture.gateway.execute(
                fixture.member, "search_approved_knowledge", args("{\"query\":\"发票抬头打印格式说明\"}"));
        assertThat(miss.get("references")).isEmpty();

        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "search_approved_knowledge", args("{\"query\":\"登录\",\"topK\":0}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "search_approved_knowledge", args("{\"query\":\"登录\",\"topK\":11}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        assertThatThrownBy(() -> fixture.gateway.execute(
                fixture.member, "search_approved_knowledge", args("{\"query\":\"a\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));

        // RAG 关闭时目录不包含检索工具，调用被白名单拒绝
        ToolTestFixture noRag = new ToolTestFixture(100);
        ReadOnlyToolCatalog catalogWithoutRag = new ReadOnlyToolCatalog(noRag.state, noRag.templates, null);
        ReadOnlyToolGateway gatewayWithoutRag = noRag.gateway(
                catalogWithoutRag, new SlidingWindowToolRateLimiter(10, Duration.ofSeconds(60), noRag.clock));
        assertThatThrownBy(() -> gatewayWithoutRag.execute(
                noRag.member, "search_approved_knowledge", args("{\"query\":\"登录失败\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("TOOL_NOT_ALLOWED"));
    }

    @Test
    void writeLikeToolsAreRejectedAndNeverTouchStateOrKnowledge() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);
        int documentsBefore = fixture.knowledgeRepository.findAll().size();
        int chunksBefore = fixture.knowledgeRepository.allChunks().size();

        for (String forbidden : List.of(
                "freeze_baseline", "confirm_baseline", "write_prd", "submit_prd", "update_prd",
                "resolve_finding", "approve_scope_addition", "accept_risk")) {
            assertThatThrownBy(() -> fixture.gateway.execute(fixture.member, forbidden, args("{}")))
                    .isInstanceOf(ToolException.class)
                    .satisfies(error -> {
                        ToolException toolError = (ToolException) error;
                        assertThat(toolError.code()).isEqualTo("TOOL_NOT_ALLOWED");
                        assertThat(toolError.getMessage()).contains(forbidden);
                    });
        }

        assertThat(fixture.audits.audits()).hasSize(8);
        assertThat(fixture.audits.audits()).allSatisfy(audit -> {
            assertThat(audit.outcome()).isEqualTo("NOT_ALLOWED");
            assertThat(audit.errorCode()).isEqualTo("TOOL_NOT_ALLOWED");
        });
        assertThat(fixture.observations.toolCalls).hasSize(8)
                .allSatisfy(metric -> assertThat(metric.outcome()).isEqualTo("NOT_ALLOWED"));
        assertThat(fixture.state.workflowLookups).isZero();
        assertThat(fixture.state.projectBriefLookups).isZero();
        assertThat(fixture.state.baselines).hasSize(2);
        assertThat(fixture.knowledgeRepository.findAll()).hasSize(documentsBefore);
        assertThat(fixture.knowledgeRepository.allChunks()).hasSize(chunksBefore);
    }

    @Test
    void permissionRateLimitArgumentsAndExecutionFailuresAreAudited() throws Exception {
        ToolTestFixture fixture = new ToolTestFixture(100);

        assertThatThrownBy(() -> fixture.gateway.execute(fixture.outsider, "get_prd_template",
                args("{\"templateVersion\":\"TPL-v1.0\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("PERMISSION_DENIED"));
        assertThat(fixture.audits.last().outcome()).isEqualTo("DENIED");

        // 限流：同一操作人 + 工具窗口内 2 次，第 3 次被拒绝
        ToolTestFixture limited = new ToolTestFixture(2);
        limited.gateway.execute(limited.member, "get_prd_template", args("{\"templateVersion\":\"TPL-v1.0\"}"));
        limited.gateway.execute(limited.member, "get_prd_template", args("{\"templateVersion\":\"TPL-v1.0\"}"));
        assertThatThrownBy(() -> limited.gateway.execute(
                limited.member, "get_prd_template", args("{\"templateVersion\":\"TPL-v1.0\"}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("RATE_LIMITED"));
        assertThat(limited.audits.last().outcome()).isEqualTo("RATE_LIMITED");
        // 不同操作人独立计数
        assertThat(limited.gateway.execute(limited.owner, "get_prd_template",
                args("{\"templateVersion\":\"TPL-v1.0\"}")).get("version").asText()).isEqualTo("TPL-v1.0");

        // 参数不是对象
        ArrayNode arrayArgs = MAPPER.createArrayNode().add("x");
        assertThatThrownBy(() -> fixture.gateway.execute(fixture.member, "get_prd_template", arrayArgs))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));
        // 空参数对象（缺必填字段）
        assertThatThrownBy(() -> fixture.gateway.execute(fixture.member, "get_prd_template", null))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("INVALID_ARGUMENTS"));

        // 处理器抛出未预期异常与 ToolException 分别映射
        ToolDefinition boom = new ToolDefinition("boom_tool", "总是抛异常", MAPPER.readTree("{\"type\":\"object\"}"),
                (context, arguments) -> {
                    throw new IllegalStateException("kaboom");
                });
        ToolDefinition notFound = new ToolDefinition("not_found_tool", "总是返回未找到",
                MAPPER.readTree("{\"type\":\"object\"}"),
                (context, arguments) -> {
                    throw new ToolException("NOT_FOUND", "没有该资源");
                });
        ReadOnlyToolCatalog customCatalog = new ReadOnlyToolCatalog(List.of(boom, notFound));
        ReadOnlyToolGateway customGateway = fixture.gateway(
                customCatalog,
                new SlidingWindowToolRateLimiter(100, Duration.ofSeconds(60), fixture.clock));
        assertThatThrownBy(() -> customGateway.execute(fixture.member, "boom_tool", args("{}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("EXECUTION_FAILED"));
        assertThat(fixture.audits.last().outcome()).isEqualTo("FAILED");
        assertThat(fixture.audits.last().errorCode()).isEqualTo("EXECUTION_FAILED");
        assertThatThrownBy(() -> customGateway.execute(fixture.member, "not_found_tool", args("{}")))
                .isInstanceOf(ToolException.class)
                .satisfies(error -> assertThat(((ToolException) error).code()).isEqualTo("NOT_FOUND"));
        assertThat(fixture.audits.last().outcome()).isEqualTo("FAILED");
        assertThat(fixture.audits.last().errorCode()).isEqualTo("NOT_FOUND");
        assertThat(customCatalog.definitions()).hasSize(2);
    }

    @Test
    void contextAuditAndRateLimiterValidation() throws Exception {
        assertThatThrownBy(() -> new ToolCallContext(" ", ActorRole.PROJECT_MEMBER, "p", "r"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolCallContext("a", ActorRole.SYSTEM, "p", "r"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ToolCallContext("a", ActorRole.PROJECT_MEMBER, " ", "r"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThatThrownBy(() -> new ToolCallAudit("a", ActorRole.PROJECT_MEMBER, "p", "t", "d", "o", null, -1,
                ToolTestFixture.NOW)).isInstanceOf(IllegalArgumentException.class);
        assertThat(new ToolCallAudit("a", ActorRole.PROJECT_MEMBER, "p", "t", "d", "o", null, 0,
                ToolTestFixture.NOW)).isNotNull();

        assertThatThrownBy(() -> new SlidingWindowToolRateLimiter(0, Duration.ofSeconds(1), Clock.systemUTC()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowToolRateLimiter(1, Duration.ZERO, Clock.systemUTC()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowToolRateLimiter(1, Duration.ofSeconds(1), null))
                .isInstanceOf(NullPointerException.class);

        // 滑动窗口过期后恢复额度
        MutableClock clock = new MutableClock(ToolTestFixture.NOW);
        SlidingWindowToolRateLimiter limiter = new SlidingWindowToolRateLimiter(2, Duration.ofSeconds(60), clock);
        assertThat(limiter.tryAcquire("a", "t")).isTrue();
        assertThat(limiter.tryAcquire("a", "t")).isTrue();
        assertThat(limiter.tryAcquire("a", "t")).isFalse();
        assertThat(limiter.tryAcquire("b", "t")).isTrue();
        assertThat(limiter.tryAcquire("a", "other")).isTrue();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("a", "t")).isFalse();
        clock.advance(Duration.ofSeconds(30));
        assertThat(limiter.tryAcquire("a", "t")).isTrue();
    }

    private static JsonNode args(String json) throws Exception {
        return MAPPER.readTree(json);
    }

    private static final class MutableClock extends Clock {
        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
