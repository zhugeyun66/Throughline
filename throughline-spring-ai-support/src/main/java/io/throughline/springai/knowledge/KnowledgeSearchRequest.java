package io.throughline.springai.knowledge;

import java.util.Objects;

/**
 * 检索请求：项目范围、调用方密级、查询语句与返回条数上限。
 *
 * @param projectId 项目标识（决定可见范围过滤）
 * @param clearance 调用方密级
 * @param query     查询语句
 * @param topK      返回条数上限
 */
public record KnowledgeSearchRequest(
        String projectId, KnowledgeClassification clearance, String query, int topK) {

    /** 查询语句最大长度，避免超长输入拖垮 Embedding 与检索。 */
    public static final int MAX_QUERY_LENGTH = 2000;

    public KnowledgeSearchRequest {
        if (projectId == null || projectId.isBlank()) {
            throw new IllegalArgumentException("projectId 不能为空");
        }
        Objects.requireNonNull(clearance, "clearance");
        if (query == null || query.isBlank()) {
            throw new IllegalArgumentException("query 不能为空");
        }
        if (query.length() > MAX_QUERY_LENGTH) {
            throw new IllegalArgumentException("query 长度不能超过 " + MAX_QUERY_LENGTH);
        }
        if (topK < 1 || topK > 20) {
            throw new IllegalArgumentException("topK 必须在 1 到 20 之间");
        }
    }
}
