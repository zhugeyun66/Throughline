package io.throughline.agentcontext;

import io.throughline.artifact.ContentHash;
import java.time.Instant;
import java.util.Objects;

/**
 * 有序上下文条目：按 {@code sessionId + sequence} 追加（技术方案 §9.4）。
 *
 * <p>每次追加带幂等键、内容哈希与所属会话的乐观锁版本，防止重试或并发 Worker 重复写入。
 * 摘要或压缩不覆盖原始记录，只能生成新的上下文版本。
 *
 * @param sessionId       会话标识
 * @param sequence        会话内单调递增序号
 * @param type            条目类型
 * @param payload         JSON 载荷
 * @param contentHash     载荷的 sha256
 * @param idempotencyKey  幂等键
 * @param status          条目状态
 * @param artifactVersion 绑定的正式产物版本
 * @param createdAt       追加时间
 */
public record ContextEntry(
        String sessionId,
        long sequence,
        EntryType type,
        String payload,
        String contentHash,
        String idempotencyKey,
        EntryStatus status,
        String artifactVersion,
        Instant createdAt) {

    public ContextEntry {
        requireText(sessionId, "sessionId");
        if (sequence < 1) {
            throw new IllegalArgumentException("sequence 必须 >= 1");
        }
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(payload, "payload");
        requireText(contentHash, "contentHash");
        if (!ContentHash.of(payload).hex().equals(contentHash)) {
            throw new IllegalArgumentException("contentHash 与载荷不一致");
        }
        requireText(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(status, "status");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    /** 追加一条新的 ACTIVE 条目。 */
    public static ContextEntry active(
            String sessionId, long sequence, EntryType type, String payload, String idempotencyKey, Instant now) {
        return new ContextEntry(
                sessionId, sequence, type, payload, ContentHash.of(payload).hex(), idempotencyKey,
                EntryStatus.ACTIVE, null, now);
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
