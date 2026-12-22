package io.throughline.application.port;

import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * 与状态迁移同事务提交的产物修订（技术方案 §5.2）。
 *
 * @param projectId     项目标识
 * @param type          产物类型
 * @param version       产物版本
 * @param content       产物内容
 * @param inputVersions 输入版本引用
 * @param author        作者
 * @param changeReason  变更原因
 * @param now           创建时间
 */
public record ArtifactRevisionDraft(
        String projectId,
        ArtifactType type,
        ArtifactVersion version,
        String content,
        Map<String, String> inputVersions,
        ArtifactAuthor author,
        String changeReason,
        Instant now) {

    public ArtifactRevisionDraft {
        Objects.requireNonNull(projectId, "projectId");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(content, "content");
        inputVersions = inputVersions == null ? Map.of() : Map.copyOf(inputVersions);
        Objects.requireNonNull(author, "author");
        Objects.requireNonNull(now, "now");
    }
}
