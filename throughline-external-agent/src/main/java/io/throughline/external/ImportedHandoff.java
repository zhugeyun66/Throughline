package io.throughline.external;

import java.time.Instant;
import java.util.Objects;

/**
 * 人工导入的交接结果：保留输入摘要与人工操作审计（技术方案 §11.3）。
 *
 * @param packageId      交接包编号
 * @param idempotencyKey 幂等键
 * @param inputDigest    导出时的输入摘要，导入时必须一致
 * @param payload        导入的契约 JSON 载荷
 * @param operator       导入操作人
 * @param importedAt     导入时间
 */
public record ImportedHandoff(
        String packageId,
        String idempotencyKey,
        String inputDigest,
        String payload,
        String operator,
        Instant importedAt) {

    public ImportedHandoff {
        requireText(packageId, "packageId");
        requireText(idempotencyKey, "idempotencyKey");
        requireText(inputDigest, "inputDigest");
        requireText(payload, "payload");
        requireText(operator, "operator");
        Objects.requireNonNull(importedAt, "importedAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
