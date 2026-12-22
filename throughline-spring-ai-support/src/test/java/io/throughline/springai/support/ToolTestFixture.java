package io.throughline.springai.support;

import io.throughline.application.security.PermissionDeniedException;
import io.throughline.application.security.ProjectPermissionChecker;
import io.throughline.application.template.InMemoryTemplateCatalog;
import io.throughline.application.template.StandardPrdTemplate;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.PrdCoverage;
import io.throughline.artifact.RequirementBaseline;
import io.throughline.artifact.RequirementItem;
import io.throughline.artifact.ReviewFinding;
import io.throughline.springai.config.AiProperties;
import io.throughline.springai.knowledge.KnowledgeApprovalStatus;
import io.throughline.springai.knowledge.KnowledgeClassification;
import io.throughline.springai.knowledge.KnowledgeDocument;
import io.throughline.springai.knowledge.KnowledgeIngestionService;
import io.throughline.springai.knowledge.KnowledgeRetrievalService;
import io.throughline.springai.knowledge.KnowledgeVectorIndex;
import io.throughline.springai.knowledge.SpringAiVectorStoreKnowledgeIndex;
import io.throughline.springai.tools.ReadOnlyToolCatalog;
import io.throughline.springai.tools.ReadOnlyToolGateway;
import io.throughline.springai.tools.SlidingWindowToolRateLimiter;
import io.throughline.springai.tools.ToolCallContext;
import io.throughline.springai.tools.ToolRateLimiter;
import io.throughline.workflow.ActorRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.ai.vectorstore.SimpleVectorStore;

/** 只读工具测试夹具：真实模板目录 + 桩项目状态 + Spring AI SimpleVectorStore 知识检索。 */
public final class ToolTestFixture {

    public static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    public static final String LOGIN_TEXT = "账号登录失败连续五次后锁定账号十五分钟。登录超时需要提示并允许重试。";

    public final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    public final StubProjectState state = new StubProjectState();
    public final InMemoryTemplateCatalog templates =
            new InMemoryTemplateCatalog(StandardPrdTemplate.publish(NOW));
    public final InMemoryKnowledgeRepository knowledgeRepository = new InMemoryKnowledgeRepository();
    public final RecordingObservationRecorder observations = new RecordingObservationRecorder();
    public final InMemoryToolAuditRepository audits = new InMemoryToolAuditRepository();
    public final KnowledgeRetrievalService retrieval;
    public final ReadOnlyToolCatalog catalog;
    public final ProjectPermissionChecker permissions;
    public final ReadOnlyToolGateway gateway;
    public final ToolCallContext member =
            new ToolCallContext("member-1", ActorRole.PROJECT_MEMBER, "project-1", "req-1");
    public final ToolCallContext owner =
            new ToolCallContext("owner-1", ActorRole.PRODUCT_DECISION_MAKER, "project-1", "req-2");
    public final ToolCallContext outsider =
            new ToolCallContext("outsider-1", ActorRole.PROJECT_MEMBER, "project-1", "req-3");

    public ToolTestFixture() {
        this(3);
    }

    public ToolTestFixture(int rateLimit) {
        seedState();
        AiProperties.Rag rag = new AiProperties.Rag(true, "simple", 3, 0.12, 80, 10, 10, 128);
        KnowledgeVectorIndex index = new SpringAiVectorStoreKnowledgeIndex(
                SimpleVectorStore.builder(new HashingEmbeddingModel(128)).build());
        retrieval = new KnowledgeRetrievalService(knowledgeRepository, index, clock, rag, observations);
        KnowledgeIngestionService ingestion = new KnowledgeIngestionService(knowledgeRepository, index, clock, rag);
        ingestion.ingest(new KnowledgeDocument(
                "doc-1", "project-1", "产品规范", "docs/spec.md", "v1", "SPEC",
                KnowledgeClassification.INTERNAL, KnowledgeApprovalStatus.APPROVED, null, null, LOGIN_TEXT,
                io.throughline.artifact.ContentHash.of(LOGIN_TEXT), 0, NOW, NOW));
        catalog = new ReadOnlyToolCatalog(state, templates, retrieval);
        permissions = (projectId, actorId, roles) -> {
            if (!"project-1".equals(projectId) || !("member-1".equals(actorId) || "owner-1".equals(actorId))) {
                throw new PermissionDeniedException(projectId, actorId, "PROJECT_MEMBER, PRODUCT_DECISION_MAKER");
            }
        };
        gateway = new ReadOnlyToolGateway(
                catalog,
                permissions,
                new SlidingWindowToolRateLimiter(rateLimit, Duration.ofSeconds(60), clock),
                audits,
                observations,
                clock);
    }

    private void seedState() {
        List<RequirementItem> items = List.of(
                RequirementItem.confirmed("S-1", RequirementItem.Kind.SCOPE, "本期范围：需求澄清到 PRD 导出"),
                RequirementItem.confirmed("N-1", RequirementItem.Kind.NON_GOAL, "非目标：代码生成"),
                RequirementItem.functional(
                        "F-1",
                        "用户可以使用账号密码登录",
                        RequirementItem.Source.USER_CONFIRMED,
                        new RequirementItem.AcceptanceCriterion("登录成功进入首页", true, false)));
        state.baselines.add(RequirementBaseline.frozen(
                ArtifactVersion.parse("REQ-v1.0"), items, NOW.minusSeconds(10)));
        state.baselines.add(RequirementBaseline.candidate(
                ArtifactVersion.parse("REQ-v1.1"), items, NOW));

        String markdown = """
                # 示例产品 PRD

                ## 范围边界 {#scope}

                本期范围：需求澄清到 PRD 导出。

                ## 功能需求 {#functional_requirements}

                ### F-01 用户登录

                - 验收：登录成功进入首页
                """;
        ArtifactVersion prdVersion = ArtifactVersion.parse("PRD-v1.0");
        state.revisions.put(ArtifactType.PRD, List.of(ArtifactRevision.create(
                ArtifactType.PRD, prdVersion, markdown, Map.of("template", "TPL-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT, "首次编写", NOW)));
        state.coverage.put(prdVersion.toString(), new PrdCoverage(
                prdVersion, Map.of("F-1", Set.of("scope", "functional_requirements"))));
        ReviewFinding finding = ReviewFinding.open(
                "R-1", ReviewFinding.Type.MISSING_EXCEPTION, ReviewFinding.Severity.MAJOR,
                Set.of("F-1"), "PRD 功能需求 F-01", "缺少登录超时处理分支", "补充超时提示与重试规则", NOW)
                .resolve("已补充超时提示与重试规则", NOW.plusSeconds(5));
        state.findings.put(prdVersion, List.of(finding));
    }

    public ReadOnlyToolGateway gateway(ReadOnlyToolCatalog toolCatalog, ToolRateLimiter limiter) {
        return new ReadOnlyToolGateway(toolCatalog, permissions, limiter, audits, observations, clock);
    }
}
