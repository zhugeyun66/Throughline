package io.throughline.springai.model;

import io.throughline.application.contract.ContractRef;
import io.throughline.springai.knowledge.KnowledgeReference;
import java.math.BigDecimal;
import java.util.List;
import java.util.Objects;

/**
 * 通过 JSON Schema 与版本契约校验的结构化输出结果。
 */
public record StructuredModelResult(
        String rawJson,
        ContractRef contract,
        String model,
        long promptTokens,
        long completionTokens,
        BigDecimal estimatedCost,
        List<KnowledgeReference> references) {

    public StructuredModelResult {
        Objects.requireNonNull(rawJson, "rawJson");
        Objects.requireNonNull(contract, "contract");
        references = references == null ? List.of() : List.copyOf(references);
        estimatedCost = estimatedCost == null ? BigDecimal.ZERO : estimatedCost;
    }
}
