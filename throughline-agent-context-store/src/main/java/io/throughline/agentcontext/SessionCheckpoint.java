package io.throughline.agentcontext;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * 检查点：最近一次完整保存、可安全恢复的位置（技术方案 §9.4）。
 *
 * @param sessionId          会话标识
 * @param checkpointSequence 检查点序号
 * @param safeSequence       可安全恢复的最大条目序号
 * @param summaryVersion     摘要版本，可为空
 * @param artifactVersions   检查点绑定的正式产物版本
 * @param idempotencyKey     幂等键
 * @param createdAt          创建时间
 */
public record SessionCheckpoint(
        String sessionId,
        long checkpointSequence,
        long safeSequence,
        String summaryVersion,
        Map<String, String> artifactVersions,
        String idempotencyKey,
        Instant createdAt) {

    public SessionCheckpoint {
        requireText(sessionId, "sessionId");
        if (checkpointSequence < 1 || safeSequence < 0) {
            throw new IllegalArgumentException("检查点序号必须 >= 1，安全序号不能为负数");
        }
        artifactVersions = artifactVersions == null ? Map.of() : Map.copyOf(artifactVersions);
        requireText(idempotencyKey, "idempotencyKey");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
