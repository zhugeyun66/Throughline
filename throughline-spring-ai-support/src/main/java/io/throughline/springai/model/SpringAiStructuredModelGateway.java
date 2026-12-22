package io.throughline.springai.model;

import io.throughline.springai.config.AiProperties;
import io.throughline.springai.knowledge.KnowledgeReference;
import io.throughline.springai.knowledge.KnowledgeReferenceAdvisor;
import java.util.List;
import java.util.Objects;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * 基于 Spring AI {@link ChatClient} 的直连模型网关：应用本模块显式装配的 Advisor，
 * 不依赖 Spring AI 自动配置，也不注册任何工具或 Agent 调度。
 */
public final class SpringAiStructuredModelGateway implements StructuredModelGateway {

    private final ChatModel chatModel;
    private final List<Advisor> advisors;
    private final AiProperties.Model pricing;

    public SpringAiStructuredModelGateway(
            ChatModel chatModel, List<Advisor> advisors, AiProperties.Model pricing) {
        this.chatModel = Objects.requireNonNull(chatModel, "chatModel");
        this.advisors = advisors == null ? List.of() : List.copyOf(advisors);
        this.pricing = Objects.requireNonNull(pricing, "pricing");
    }

    @Override
    public ModelInvocationResult invoke(StructuredModelRequest request) {
        Objects.requireNonNull(request, "request");
        ChatClient.ChatClientRequestSpec spec = ChatClient.create(chatModel)
                .prompt()
                .system(request.systemPrompt())
                .user(request.userPrompt());
        boolean hasAdvisors = !advisors.isEmpty();
        boolean hasReferenceRequest = request.referenceRequest() != null;
        if (hasAdvisors || hasReferenceRequest) {
            spec = spec.advisors(advisorSpec -> {
                if (hasAdvisors) {
                    advisorSpec.advisors(advisors);
                }
                if (hasReferenceRequest) {
                    advisorSpec.param(KnowledgeReferenceAdvisor.REQUEST_CONTEXT_KEY, request.referenceRequest());
                }
            });
        }
        ChatClientResponse response = spec.call().chatClientResponse();
        if (response == null) {
            throw new IllegalStateException("模型返回空响应");
        }
        ChatResponse chatResponse = response.chatResponse();
        String rawText = null;
        if (chatResponse != null && chatResponse.getResult() != null
                && chatResponse.getResult().getOutput() != null) {
            rawText = chatResponse.getResult().getOutput().getText();
        }
        String model = "unknown";
        long promptTokens = 0;
        long completionTokens = 0;
        if (chatResponse != null && chatResponse.getMetadata() != null) {
            if (chatResponse.getMetadata().getModel() != null && !chatResponse.getMetadata().getModel().isBlank()) {
                model = chatResponse.getMetadata().getModel();
            }
            Usage usage = chatResponse.getMetadata().getUsage();
            if (usage != null) {
                promptTokens = tokenCount(usage.getPromptTokens());
                completionTokens = tokenCount(usage.getCompletionTokens());
            }
        }
        List<KnowledgeReference> references = List.of();
        if (response.context() != null) {
            Object rawReferences = response.context().get(KnowledgeReferenceAdvisor.RESPONSE_REFERENCES_KEY);
            if (rawReferences instanceof List<?> list) {
                references = list.stream()
                        .filter(KnowledgeReference.class::isInstance)
                        .map(KnowledgeReference.class::cast)
                        .toList();
            }
        }
        return new ModelInvocationResult(
                rawText,
                model,
                promptTokens,
                completionTokens,
                ModelCost.estimate(pricing, promptTokens, completionTokens),
                references);
    }

    private static long tokenCount(Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }
}
