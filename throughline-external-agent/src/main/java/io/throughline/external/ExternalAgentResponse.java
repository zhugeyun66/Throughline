package io.throughline.external;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Objects;

/**
 * 外部 Agent 的原始响应（技术方案 §11.1）。
 *
 * <p>响应一律视为不可信数据：必须先通过版本化契约校验与领域校验才能形成候选产物。
 *
 * @param payload           契约 JSON 载荷
 * @param externalSessionId 外部 Agent 侧会话标识
 * @param inputTokens       输入 Token 数
 * @param outputTokens      输出 Token 数
 * @param cost              本次调用费用
 * @param elapsed           调用耗时
 */
public record ExternalAgentResponse(
        String payload,
        String externalSessionId,
        long inputTokens,
        long outputTokens,
        BigDecimal cost,
        Duration elapsed) {

    public ExternalAgentResponse {
        Objects.requireNonNull(payload, "payload");
        if (inputTokens < 0 || outputTokens < 0) {
            throw new IllegalArgumentException("Token 数不能为负数");
        }
        elapsed = elapsed == null ? Duration.ZERO : elapsed;
    }

    /** 只有载荷的最小响应。 */
    public static ExternalAgentResponse of(String payload) {
        return new ExternalAgentResponse(payload, null, 0, 0, null, Duration.ZERO);
    }
}
