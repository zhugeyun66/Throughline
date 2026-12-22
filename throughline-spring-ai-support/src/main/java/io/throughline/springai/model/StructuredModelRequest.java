package io.throughline.springai.model;

import io.throughline.application.contract.ContractRef;
import io.throughline.springai.knowledge.KnowledgeSearchRequest;
import java.util.Objects;

/**
 * 直连模型调用请求：契约 + 系统/用户提示词 + 可选的知识检索范围。
 *
 * <p>模型只产出候选 JSON；结果仍由平台 {@code ContractValidator} 与领域校验决定是否可用，
 * 不会直接写入产物或推进工作流。
 *
 * @param contract         输出契约（决定 JSON Schema 与版本）
 * @param systemPrompt     系统提示词
 * @param userPrompt       用户提示词
 * @param referenceRequest 可选的知识检索范围；为 null 时不注入参考知识
 */
public record StructuredModelRequest(
        ContractRef contract,
        String systemPrompt,
        String userPrompt,
        KnowledgeSearchRequest referenceRequest) {

    public StructuredModelRequest {
        Objects.requireNonNull(contract, "contract");
        requireText(systemPrompt, "systemPrompt");
        requireText(userPrompt, "userPrompt");
    }

    /** 不带知识检索的请求。 */
    public static StructuredModelRequest of(ContractRef contract, String systemPrompt, String userPrompt) {
        return new StructuredModelRequest(contract, systemPrompt, userPrompt, null);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
