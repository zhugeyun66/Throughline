package io.throughline.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.Artifact;
import io.throughline.artifact.ArtifactAuthor;
import io.throughline.artifact.ArtifactRevision;
import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.ContentHash;
import io.throughline.persistence.artifact.ArtifactRepository;
import io.throughline.persistence.artifact.DuplicateArtifactRevisionException;
import io.throughline.persistence.workflow.ArtifactWrite;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ArtifactRepositoryIT extends AbstractPersistenceIT {

    private static final Instant NOW = Instant.parse("2026-12-21T00:00:00Z");

    @Autowired
    private ArtifactRepository artifactRepository;

    @Test
    void appendAndReadRevisions() {
        UUID firstId = artifactRepository.append(write("project-1", ArtifactType.PRD, 1, 0, "PRD v1.0"));
        UUID secondId = artifactRepository.append(write("project-1", ArtifactType.PRD, 1, 1, "PRD v1.1"));

        ArtifactRevision first = artifactRepository
                .findRevision("project-1", ArtifactType.PRD, ArtifactVersion.of(ArtifactType.PRD, 1, 0))
                .orElseThrow();
        Artifact artifact = artifactRepository.findArtifact("project-1", ArtifactType.PRD).orElseThrow();

        assertThat(first.id()).isEqualTo(firstId);
        assertThat(artifact.revisions()).extracting(ArtifactRevision::id).containsExactly(firstId, secondId);
        assertThat(artifact.nextVersion()).isEqualTo(ArtifactVersion.of(ArtifactType.PRD, 1, 2));
        assertThat(artifactRepository.findArtifact("other-project", ArtifactType.PRD)).isEmpty();
    }

    @Test
    void duplicateVersionIsRejectedAndAppendIfAbsentIsIdempotent() {
        ArtifactWrite write = write("project-1", ArtifactType.PRD, 1, 0, "PRD v1.0");

        assertThat(artifactRepository.appendIfAbsent(write)).isTrue();
        assertThat(artifactRepository.appendIfAbsent(write)).isFalse();
        assertThatThrownBy(() -> artifactRepository.append(write))
                .isInstanceOf(DuplicateArtifactRevisionException.class);
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);
    }

    @Test
    void revisionsAreIsolatedByProjectAndType() {
        artifactRepository.append(write("project-1", ArtifactType.PRD, 1, 0, "PRD"));
        artifactRepository.append(write("project-1", ArtifactType.REVIEW_REPORT, 1, 0, "REV"));
        artifactRepository.append(write("project-2", ArtifactType.PRD, 1, 0, "PRD-2"));

        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.PRD)).hasSize(1);
        assertThat(artifactRepository.findRevisions("project-1", ArtifactType.REVIEW_REPORT)).hasSize(1);
        assertThat(artifactRepository.findRevisions("project-2", ArtifactType.PRD)).hasSize(1);
        assertThat(artifactRepository.findRevisions("project-2", ArtifactType.REVIEW_REPORT)).isEmpty();
    }

    @Test
    void contentHashAndInputVersionsRoundTrip() {
        artifactRepository.append(new ArtifactWrite(
                "project-1",
                ArtifactType.PRD,
                ArtifactVersion.of(ArtifactType.PRD, 1, 0),
                "完整 PRD 内容",
                Map.of("requirementBaseline", "REQ-v1.0", "template", "TPL-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "首次编写",
                NOW));

        ArtifactRevision revision = artifactRepository.findRevisions("project-1", ArtifactType.PRD).get(0);

        assertThat(revision.sha256()).isEqualTo(ContentHash.of("完整 PRD 内容"));
        assertThat(revision.inputVersions())
                .containsEntry("requirementBaseline", "REQ-v1.0")
                .containsEntry("template", "TPL-v1.0");
        assertThat(revision.author()).isEqualTo(ArtifactAuthor.PRD_AUTHOR_AGENT);
        assertThat(revision.changeReason()).isEqualTo("首次编写");
        assertThat(revision.createdAt()).isEqualTo(NOW);
        assertThat(revision.type()).isEqualTo(ArtifactType.PRD);
    }

    private static ArtifactWrite write(String projectId, ArtifactType type, int major, int minor, String content) {
        return new ArtifactWrite(
                projectId,
                type,
                ArtifactVersion.of(type, major, minor),
                content,
                Map.of("source", "test"),
                ArtifactAuthor.PRD_AUTHOR_AGENT,
                "变更说明",
                NOW);
    }
}
