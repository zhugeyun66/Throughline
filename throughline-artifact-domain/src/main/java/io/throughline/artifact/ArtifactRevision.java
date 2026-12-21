package io.throughline.artifact;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/**
 * 不可变的产物修订：内容、sha256、输入版本引用、作者与变更原因。
 *
 * <p>输入版本引用用于回答“这份 PRD 基于哪版需求和哪版模板”（技术方案 §5.2）。
 * 约定键：{@code requirementBaseline}、{@code template}、{@code prd}、{@code reviewReport}。
 */
public record ArtifactRevision(
        UUID id,
        ArtifactType type,
        ArtifactVersion version,
        String content,
        ContentHash sha256,
        Map<String, String> inputVersions,
        ArtifactAuthor author,
        String changeReason,
        Instant createdAt) {

    public ArtifactRevision {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(version, "version");
        if (version.type() != type) {
            throw new IllegalArgumentException("版本类型 " + version.type() + " 与产物类型 " + type + " 不一致");
        }
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(sha256, "sha256");
        if (!ContentHash.of(content).equals(sha256)) {
            throw new IllegalArgumentException("sha256 与内容不一致");
        }
        inputVersions = copyInputVersions(inputVersions);
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public static ArtifactRevision create(
            ArtifactType type,
            ArtifactVersion version,
            String content,
            Map<String, String> inputVersions,
            ArtifactAuthor author,
            String changeReason,
            Instant now) {
        return new ArtifactRevision(
                UUID.randomUUID(), type, version, content, ContentHash.of(content), inputVersions, author, changeReason, now);
    }

    private static Map<String, String> copyInputVersions(Map<String, String> inputVersions) {
        if (inputVersions == null) {
            return Map.of();
        }
        inputVersions.forEach((key, value) -> {
            Texts.requireText(key, "inputVersions 的键");
            Texts.requireText(value, "inputVersions 的值");
        });
        return Map.copyOf(inputVersions);
    }
}