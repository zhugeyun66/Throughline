package io.throughline.springai.model;

import io.throughline.springai.config.AiProperties;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * 模型调用费用估算：按每千 Token 单价计算；单价为 0 时费用为 0。
 */
public final class ModelCost {

    private ModelCost() {
    }

    public static BigDecimal estimate(AiProperties.Model pricing, long promptTokens, long completionTokens) {
        Objects.requireNonNull(pricing, "pricing");
        if (pricing.promptPricePer1kTokens() <= 0 && pricing.completionPricePer1kTokens() <= 0) {
            return BigDecimal.ZERO;
        }
        BigDecimal prompt = BigDecimal.valueOf(Math.max(0, promptTokens))
                .multiply(BigDecimal.valueOf(pricing.promptPricePer1kTokens()));
        BigDecimal completion = BigDecimal.valueOf(Math.max(0, completionTokens))
                .multiply(BigDecimal.valueOf(pricing.completionPricePer1kTokens()));
        return prompt.add(completion)
                .divide(BigDecimal.valueOf(1000), 6, RoundingMode.HALF_UP);
    }
}
