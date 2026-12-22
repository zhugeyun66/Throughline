package io.throughline.springai.config;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import io.throughline.application.contract.ContractValidator;
import io.throughline.application.port.ProjectStatePort;
import io.throughline.application.port.TemplateCatalog;
import io.throughline.springai.knowledge.JdbcKnowledgeRepository;
import io.throughline.springai.knowledge.KnowledgeIngestionService;
import io.throughline.springai.knowledge.KnowledgeReferenceAdvisor;
import io.throughline.springai.knowledge.KnowledgeRepository;
import io.throughline.springai.knowledge.KnowledgeRetrievalService;
import io.throughline.springai.knowledge.KnowledgeVectorIndex;
import io.throughline.springai.knowledge.SpringAiVectorStoreKnowledgeIndex;
import io.throughline.springai.model.SpringAiStructuredModelGateway;
import io.throughline.springai.model.StructuredModelGateway;
import io.throughline.springai.model.StructuredModelService;
import io.throughline.springai.observation.AiObservationAdvisor;
import io.throughline.springai.observation.AiObservationRecorder;
import io.throughline.springai.observation.MicrometerAiObservationRecorder;
import io.throughline.springai.tools.JdbcToolCallAuditRepository;
import io.throughline.springai.tools.McpController;
import io.throughline.springai.tools.McpJsonRpcHandler;
import io.throughline.springai.tools.ReadOnlyToolCatalog;
import io.throughline.springai.tools.ReadOnlyToolGateway;
import io.throughline.springai.tools.SlidingWindowToolRateLimiter;
import io.throughline.springai.tools.ToolCallAuditRepository;
import io.throughline.springai.tools.ToolRateLimiter;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.pgvector.PgVectorStore;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Spring AI 可选增强装配（技术方案 §10.5）。
 *
 * <p>总开关 {@code throughline.ai.enabled} 默认关闭；只有显式开启后才创建模型、知识检索、
 * 只读 MCP 工具网关与观测 Bean。不引入 Spring AI starter 自动配置，模型与向量存储实例均由本配置
 * 按需显式构建，避免与 AgentScope 重复注册模型客户端、工具提供者或观测拦截器。
 */
@Configuration
@EnableConfigurationProperties(AiProperties.class)
@ConditionalOnProperty(prefix = "throughline.ai", name = "enabled", havingValue = "true")
public class SpringAiSupportConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AiObservationRecorder aiObservationRecorder(
            ObjectProvider<MeterRegistry> registries, AiProperties properties) {
        if (!properties.observation().enabled()) {
            return AiObservationRecorder.noop();
        }
        return new MicrometerAiObservationRecorder(registries.getIfAvailable(SimpleMeterRegistry::new));
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.model", name = "enabled", havingValue = "true")
    public AiObservationAdvisor aiObservationAdvisor(AiObservationRecorder recorder, AiProperties properties) {
        return new AiObservationAdvisor(recorder, properties.model());
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.model", name = "enabled", havingValue = "true")
    public StructuredModelGateway structuredModelGateway(
            ObjectProvider<ChatModel> chatModels, ObjectProvider<CallAdvisor> advisors, AiProperties properties) {
        ChatModel chatModel = chatModels.getIfAvailable();
        if (chatModel == null) {
            throw new IllegalStateException("启用 throughline.ai.model.enabled 需要提供 Spring AI ChatModel Bean");
        }
        List<Advisor> advisorList = advisors.orderedStream().map(advisor -> (Advisor) advisor).toList();
        return new SpringAiStructuredModelGateway(chatModel, advisorList, properties.model());
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.model", name = "enabled", havingValue = "true")
    public StructuredModelService structuredModelService(
            StructuredModelGateway gateway, AiObservationRecorder recorder) {
        return new StructuredModelService(gateway, new ContractValidator(), recorder);
    }

    @Bean
    @ConditionalOnMissingBean(KnowledgeRepository.class)
    @ConditionalOnProperty(prefix = "throughline.ai.rag", name = "enabled", havingValue = "true")
    public KnowledgeRepository knowledgeRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcKnowledgeRepository(jdbcTemplate);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.rag", name = "enabled", havingValue = "true")
    public KnowledgeVectorIndex knowledgeVectorIndex(
            JdbcTemplate jdbcTemplate, ObjectProvider<EmbeddingModel> embeddings, AiProperties properties) {
        EmbeddingModel embeddingModel = embeddings.getIfAvailable();
        if (embeddingModel == null) {
            throw new IllegalStateException("启用 throughline.ai.rag.enabled 需要提供 Spring AI EmbeddingModel Bean");
        }
        VectorStore vectorStore;
        if ("simple".equals(properties.rag().vectorStore())) {
            vectorStore = SimpleVectorStore.builder(embeddingModel).build();
        } else {
            PgVectorStore pgVectorStore = PgVectorStore.builder(jdbcTemplate, embeddingModel)
                    .schemaName("throughline")
                    .vectorTableName("knowledge_vector")
                    .dimensions(properties.rag().dimensions())
                    .initializeSchema(true)
                    .build();
            pgVectorStore.afterPropertiesSet();
            vectorStore = pgVectorStore;
        }
        return new SpringAiVectorStoreKnowledgeIndex(vectorStore);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.rag", name = "enabled", havingValue = "true")
    public KnowledgeIngestionService knowledgeIngestionService(
            KnowledgeRepository repository, KnowledgeVectorIndex index, Clock clock, AiProperties properties) {
        return new KnowledgeIngestionService(repository, index, clock, properties.rag());
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.rag", name = "enabled", havingValue = "true")
    public KnowledgeRetrievalService knowledgeRetrievalService(
            KnowledgeRepository repository,
            KnowledgeVectorIndex index,
            Clock clock,
            AiProperties properties,
            AiObservationRecorder observations) {
        return new KnowledgeRetrievalService(repository, index, clock, properties.rag(), observations);
    }

    @Bean
    @ConditionalOnProperty(
            prefix = "throughline.ai", name = {"rag.enabled", "model.enabled"}, havingValue = "true")
    public KnowledgeReferenceAdvisor knowledgeReferenceAdvisor(KnowledgeRetrievalService retrieval) {
        return new KnowledgeReferenceAdvisor(retrieval);
    }

    @Bean
    @ConditionalOnMissingBean(ToolCallAuditRepository.class)
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public ToolCallAuditRepository toolCallAuditRepository(JdbcTemplate jdbcTemplate) {
        return new JdbcToolCallAuditRepository(jdbcTemplate);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public ReadOnlyToolCatalog readOnlyToolCatalog(
            ProjectStatePort state,
            TemplateCatalog templates,
            ObjectProvider<KnowledgeRetrievalService> retrieval) {
        return new ReadOnlyToolCatalog(state, templates, retrieval.getIfAvailable());
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public ToolRateLimiter toolRateLimiter(AiProperties properties, Clock clock) {
        return new SlidingWindowToolRateLimiter(
                properties.tools().rateLimitPerMinute(),
                Duration.ofSeconds(properties.tools().rateLimitWindowSeconds()),
                clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public ReadOnlyToolGateway readOnlyToolGateway(
            ReadOnlyToolCatalog catalog,
            io.throughline.application.security.ProjectPermissionChecker permissions,
            ToolRateLimiter rateLimiter,
            ToolCallAuditRepository audits,
            AiObservationRecorder observations,
            Clock clock) {
        return new ReadOnlyToolGateway(catalog, permissions, rateLimiter, audits, observations, clock);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public McpJsonRpcHandler mcpJsonRpcHandler(ReadOnlyToolGateway gateway, ReadOnlyToolCatalog catalog) {
        return new McpJsonRpcHandler(gateway, catalog);
    }

    @Bean
    @ConditionalOnProperty(prefix = "throughline.ai.tools", name = "enabled", havingValue = "true")
    public McpController mcpController(McpJsonRpcHandler handler) {
        return new McpController(handler);
    }
}
