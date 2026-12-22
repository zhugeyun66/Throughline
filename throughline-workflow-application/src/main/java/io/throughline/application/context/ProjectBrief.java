package io.throughline.application.context;

import java.time.Instant;
import java.util.Objects;

/**
 * 项目原始需求：用户提交的一段业务背景，是需求澄清的起点。
 *
 * @param projectId      项目标识
 * @param rawRequirement 原始需求文本
 * @param createdAt      创建时间
 */
public record ProjectBrief(String projectId, String rawRequirement, Instant createdAt) {

    public ProjectBrief {
        requireText(projectId, "projectId");
        requireText(rawRequirement, "rawRequirement");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
    }
}
