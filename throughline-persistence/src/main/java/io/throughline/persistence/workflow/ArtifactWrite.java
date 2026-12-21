package io.throughline.persistence.workflow;

import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import java.time.Instant;
import java.util.Map;

/**
 * 与状态迁移同事务提交的产物修订。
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
public record ArtifactWrite(
        String projectId,
        ArtifactType type,
        ArtifactVersion version,
        String content,
        Map<String, String> inputVersions,
        ArtifactAuthor author,
        String changeReason,
        Instant now) {
}