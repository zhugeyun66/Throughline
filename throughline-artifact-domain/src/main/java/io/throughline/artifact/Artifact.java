package io.throughline.artifact;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * 产物聚合：同一项目、同一类型产物的不可变修订序列。
 *
 * <p>修订只追加；新版本必须高于已有版本，且只能由该类型允许的作者写入（技术方案 §2.3、§5.2）。
 */
public final class Artifact {

    private final UUID id;
    private final String projectId;
    private final ArtifactType type;
    private final List<ArtifactRevision> revisions = new ArrayList<>();

    private Artifact(UUID id, String projectId, ArtifactType type) {
        this.id = Objects.requireNonNull(id, "id");
        this.projectId = Texts.requireText(projectId, "projectId");
        this.type = Objects.requireNonNull(type, "type");
    }

    public static Artifact create(UUID id, String projectId, ArtifactType type) {
        return new Artifact(id, projectId, type);
    }

    /** 从持久化数据重建聚合。 */
    public static Artifact rehydrate(UUID id, String projectId, ArtifactType type, List<ArtifactRevision> revisions) {
        Artifact artifact = new Artifact(id, projectId, type);
        Objects.requireNonNull(revisions, "revisions");
        for (ArtifactRevision revision : revisions) {
            if (revision.type() != type) {
                throw new IllegalArgumentException("修订类型与产物类型不一致");
            }
            artifact.revisions.add(revision);
        }
        return artifact;
    }

    /** 追加一个新修订。 */
    public ArtifactRevision append(
            ArtifactVersion version,
            String content,
            Map<String, String> inputVersions,
            ArtifactAuthor author,
            String changeReason,
            Instant now) {
        Objects.requireNonNull(version, "version");
        Objects.requireNonNull(author, "author");
        if (version.type() != type) {
            throw new IllegalArgumentException("版本类型 " + version.type() + " 与产物类型 " + type + " 不一致");
        }
        if (!type.allowedAuthors().contains(author)) {
            throw new IllegalArgumentException("产物 " + type + " 只能由 " + type.allowedAuthors() + " 写入");
        }
        Optional<ArtifactRevision> current = latest();
        if (current.isPresent() && !version.isAfter(current.get().version())) {
            throw new IllegalArgumentException("新版本 " + version + " 必须高于已有版本 " + current.get().version());
        }
        ArtifactRevision revision =
                ArtifactRevision.create(type, version, content, inputVersions, author, changeReason, now);
        revisions.add(revision);
        return revision;
    }

    /** 追加到下一个修订版本（首个版本为 v1.0）。 */
    public ArtifactRevision appendNext(
            String content, Map<String, String> inputVersions, ArtifactAuthor author, String changeReason, Instant now) {
        return append(nextVersion(), content, inputVersions, author, changeReason, now);
    }

    public ArtifactVersion nextVersion() {
        return latest().map(revision -> revision.version().nextMinor())
                .orElseGet(() -> ArtifactVersion.of(type, 1, 0));
    }

    public Optional<ArtifactRevision> latest() {
        return revisions.isEmpty() ? Optional.empty() : Optional.of(revisions.get(revisions.size() - 1));
    }

    public Optional<ArtifactRevision> revision(ArtifactVersion version) {
        return revisions.stream().filter(revision -> revision.version().equals(version)).findFirst();
    }

    public List<ArtifactRevision> revisions() {
        return List.copyOf(revisions);
    }

    public UUID id() {
        return id;
    }

    public String projectId() {
        return projectId;
    }

    public ArtifactType type() {
        return type;
    }
}