package io.throughline.springai.observation;

import io.throughline.springai.config.AiProperties;
import io.throughline.springai.knowledge.KnowledgeReferenceAdvisor;
import io.throughline.springai.model.ModelCost;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.core.Ordered;

/**
 * AI 观测 Advisor：包裹直连模型调用，记录耗时、Token、估算费用、注入的引用数以及失败类型。
 *
 * <p>通过 Spring AI Advisor SPI 注册且只由本模块构建的 ChatClient 使用，不注册任何自动配置或
 * 全局工具回调，避免与 AgentScope 重复注册（技术方案 §10.5）。
 */
public final class AiObservationAdvisor implements CallAdvisor {

    public static final String NAME = "throughlineAiObservationAdvisor";

    private final AiObservationRecorder recorder;
    private final AiProperties.Model pricing;

    public AiObservationAdvisor(AiObservationRecorder recorder, AiProperties.Model pricing) {
        this.recorder = Objects.requireNonNull(recorder, "recorder");
        this.pricing = Objects.requireNonNull(pricing, "pricing");
    }

    @Override
    public String getName() {
        return NAME;
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        long started = System.nanoTime();
        try {
            ChatClientResponse response = chain.nextCall(request);
            ChatResponse chatResponse = response == null ? null : response.chatResponse();
            String model = modelOf(chatResponse);
            Usage usage = usageOf(chatResponse);
            long promptTokens = tokenCount(usage == null ? null : usage.getPromptTokens());
            long completionTokens = tokenCount(usage == null ? null : usage.getCompletionTokens());
            int referenceCount = referenceCount(response);
            recorder.recordModelCall(new AiObservationRecorder.ModelCallMetric(
                    model,
                    promptTokens,
                    completionTokens,
                    ModelCost.estimate(pricing, promptTokens, completionTokens),
                    System.nanoTime() - started,
                    true,
                    referenceCount,
                    null));
            return response;
        } catch (RuntimeException e) {
            recorder.recordModelCall(new AiObservationRecorder.ModelCallMetric(
                    "unknown", 0, 0, BigDecimal.ZERO, System.nanoTime() - started, false, 0,
                    e.getClass().getSimpleName()));
            throw e;
        }
    }

    private static String modelOf(ChatResponse response) {
        if (response == null || response.getMetadata() == null) {
            return "unknown";
        }
        String model = response.getMetadata().getModel();
        return model == null || model.isBlank() ? "unknown" : model;
    }

    private static Usage usageOf(ChatResponse response) {
        return response == null || response.getMetadata() == null ? null : response.getMetadata().getUsage();
    }

    private static long tokenCount(Integer value) {
        return value == null ? 0 : Math.max(0, value);
    }

    private static int referenceCount(ChatClientResponse response) {
        if (response == null || response.context() == null) {
            return 0;
        }
        Object references = response.context().get(KnowledgeReferenceAdvisor.RESPONSE_REFERENCES_KEY);
        return references instanceof List<?> list ? list.size() : 0;
    }
}
