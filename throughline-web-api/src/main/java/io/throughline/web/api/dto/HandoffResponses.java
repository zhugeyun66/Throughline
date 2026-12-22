package io.throughline.web.api.dto;

import java.time.Instant;

/**
 * 半自动交接包导入响应 DTO。
 */
public final class HandoffResponses {

    private HandoffResponses() {
    }

    /**
     * 已导入的交接结果。
     *
     * @param packageId      交接包编号
     * @param idempotencyKey 幂等键（后续同一任务调用直接复用该结果）
     * @param inputDigest    导出时的输入摘要
     * @param operator       导入操作人
     * @param importedAt     导入时间
     */
    public record Imported(
            String packageId,
            String idempotencyKey,
            String inputDigest,
            String operator,
            Instant importedAt) {
    }
}
