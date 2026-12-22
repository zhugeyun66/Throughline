package io.throughline.application.agent;

import io.throughline.application.contract.ContractRef;
import java.math.BigDecimal;
import java.util.Objects;

/**
 * Agent 返回的原始结果：业务内容 + 结构化元数据（技术方案 §5.3）。
 *
 * <p>原始结果一律视为不可信数据：必须先通过版本化 JSON Schema 校验与领域校验，
 * 才能形成候选产物或推进工作流。
 *
 * @param contractId        声明的契约标识
 * @param contractVersion   声明的契约版本
 * @param payload           原始 JSON 载荷
 * @param inputTokens       输入 Token 数
 * @param outputTokens      输出 Token 数
 * @param cost              本次调用费用
 * @param externalSessionId 外部 Agent 侧会话标识，可为空
 */
public record AgentRawResponse(
        String contractId,
        String contractVersion,
        String payload,
        long inputTokens,
        long outputTokens,
        BigDecimal cost,
        String externalSessionId) {

    public AgentRawResponse {
        requireText(contractId, "contractId");
        requireText(contractVersion, "contractVersion");
        Objects.requireNonNull(payload, "payload");
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("Token 数不能为负数");
        }
    }

    /** 使用指定契约的原始 JSON 载荷，不带计费信息。 */
    public static AgentRawResponse of(ContractRef contract, String payload) {
        return new AgentRawResponse(contract.contractId(), contract.version(), payload, 0, 0, null, null);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
