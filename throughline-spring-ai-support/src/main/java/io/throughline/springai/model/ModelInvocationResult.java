package io.throughline.springai.model;

import io.throughline.springai.knowledge.KnowledgeReference;
import java.math.BigDecimal;
import java.util.List;

/**
 * 直连模型网关的原始调用结果（尚未经过契约校验）。
 *
 * @param rawText          模型返回的文本（预期为 JSON）
 * @param model            模型标识
 * @param promptTokens     输入 Token
 * @param completionTokens 输出 Token
 * @param estimatedCost    估算费用
 * @param references       本次注入的参考知识
 */
public record ModelInvocationResult(
        String rawText,
        String model,
        long promptTokens,
        long completionTokens,
        BigDecimal estimatedCost,
        List<KnowledgeReference> references) {

    public ModelInvocationResult {
        references = references == null ? List.of() : List.copyOf(references);
        estimatedCost = estimatedCost == null ? BigDecimal.ZERO : estimatedCost;
        if (promptTokens < 0 || completionTokens < 0) {
            throw new IllegalArgumentException("Token 数不能为负数");
        }
    }
}
