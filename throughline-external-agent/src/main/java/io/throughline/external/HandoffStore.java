package io.throughline.external;

import java.time.Instant;
import java.util.Optional;

/**
 * 交接包存储端口：导出标准交接包、查询人工导入结果（技术方案 §11.3）。
 *
 * <p>导入必须校验输入摘要，并记录操作人与时间，作为人工操作审计。
 */
public interface HandoffStore {

    /** 导出交接包；同一幂等键重复导出返回同一交接包。 */
    HandoffPackage export(ExternalAgentRequest request, String instructions, Instant now);

    /** 查询人工导入结果。 */
    Optional<ImportedHandoff> findImported(String idempotencyKey);

    /** 按编号读取交接包。 */
    Optional<HandoffPackage> findPackage(String packageId);

    /**
     * 导入人工结果。
     *
     * @throws IllegalArgumentException 输入摘要与导出时不一致
     */
    ImportedHandoff importResult(String packageId, String payload, String operator, Instant now);
}
