package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ArtifactTest {

    private static final UUID ID = UUID.randomUUID();

    @Test
    void appendNextCreatesIncreasingVersions() {
        Artifact artifact = Artifact.create(ID, "project-1", ArtifactType.PRD);

        ArtifactRevision first = artifact.appendNext(
                "# PRD v1.0", Map.of("requirementBaseline", "REQ-v1.0", "template", "TPL-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT, "首次编写", ArtifactFixtures.NOW);
        ArtifactRevision second = artifact.appendNext(
                "# PRD v1.1", Map.of("requirementBaseline", "REQ-v1.0", "template", "TPL-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT, "按评审修订", ArtifactFixtures.LATER);

        assertThat(first.version()).isEqualTo(ArtifactFixtures.prd(1, 0));
        assertThat(second.version()).isEqualTo(ArtifactFixtures.prd(1, 1));
        assertThat(artifact.latest()).contains(second);
        assertThat(artifact.revision(ArtifactFixtures.prd(1, 0))).contains(first);
        assertThat(artifact.revision(ArtifactFixtures.prd(9, 9))).isEmpty();
        assertThat(artifact.revisions()).containsExactly(first, second);
        assertThat(artifact.nextVersion()).isEqualTo(ArtifactFixtures.prd(1, 2));
        assertThat(artifact.id()).isEqualTo(ID);
        assertThat(artifact.projectId()).isEqualTo("project-1");
        assertThat(artifact.type()).isEqualTo(ArtifactType.PRD);
    }

    @Test
    void revisionCarriesHashAndInputVersions() {
        Artifact artifact = Artifact.create(ID, "project-1", ArtifactType.PRD);

        ArtifactRevision revision = artifact.appendNext(
                "内容", Map.of("requirementBaseline", "REQ-v1.0"), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW);

        assertThat(revision.sha256()).isEqualTo(ContentHash.of("内容"));
        assertThat(revision.inputVersions()).containsEntry("requirementBaseline", "REQ-v1.0");
        assertThat(revision.author()).isEqualTo(ArtifactAuthor.PRD_AUTHOR_AGENT);
        assertThat(revision.changeReason()).isNull();
        assertThat(revision.createdAt()).isEqualTo(ArtifactFixtures.NOW);
        assertThat(revision.type()).isEqualTo(ArtifactType.PRD);
    }

    @Test
    void newVersionMustBeHigherThanExisting() {
        Artifact artifact = Artifact.create(ID, "project-1", ArtifactType.PRD);
        artifact.appendNext("v1", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW);

        assertThatThrownBy(() -> artifact.append(
                ArtifactFixtures.prd(1, 0), "重复版本", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> artifact.append(
                ArtifactFixtures.prd(0, 9), "更低版本", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(artifact.revisions()).hasSize(1);
    }

    @Test
    void enforcesSingleWriterPerArtifactType() {
        Artifact prd = Artifact.create(ID, "project-1", ArtifactType.PRD);

        assertThatThrownBy(() -> prd.appendNext(
                "评审员直接改 PRD", Map.of(), ArtifactAuthor.PRD_REVIEWER_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> prd.appendNext(
                "用户直接改 PRD", Map.of(), ArtifactAuthor.USER, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(prd.revisions()).isEmpty();

        Artifact review = Artifact.create(UUID.randomUUID(), "project-1", ArtifactType.REVIEW_REPORT);
        assertThatThrownBy(() -> review.appendNext(
                "作者自评", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rejectsVersionOfAnotherType() {
        Artifact artifact = Artifact.create(ID, "project-1", ArtifactType.PRD);

        assertThatThrownBy(() -> artifact.append(
                ArtifactFixtures.req(1, 0), "类型不符", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void rehydrateRestoresRevisions() {
        ArtifactRevision revision = ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.prd(1, 0), "内容", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW);

        Artifact artifact = Artifact.rehydrate(ID, "project-1", ArtifactType.PRD, List.of(revision));

        assertThat(artifact.latest()).contains(revision);
        assertThatThrownBy(() -> Artifact.rehydrate(ID, "project-1", ArtifactType.REVIEW_REPORT, List.of(revision)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void revisionRejectsTamperedContent() {
        assertThatThrownBy(() -> new ArtifactRevision(
                UUID.randomUUID(), ArtifactType.PRD, ArtifactFixtures.prd(1, 0), "被篡改的内容",
                ContentHash.of("原始内容"), Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void revisionValidatesArguments() {
        assertThatThrownBy(() -> ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.req(1, 0), "内容", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.prd(1, 0), "内容", Map.of(" ", "REQ-v1.0"),
                ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.prd(1, 0), "内容", Map.of("template", " "),
                ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.prd(1, 0), null, Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ArtifactRevision.create(
                ArtifactType.PRD, ArtifactFixtures.prd(1, 0), "内容", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null,
                null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void artifactValidatesArguments() {
        assertThatThrownBy(() -> Artifact.create(ID, " ", ArtifactType.PRD)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Artifact.create(ID, "project-1", null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Artifact.create(null, "project-1", ArtifactType.PRD))
                .isInstanceOf(NullPointerException.class);

        Artifact artifact = Artifact.create(ID, "project-1", ArtifactType.PRD);
        assertThatThrownBy(() -> artifact.append(
                null, "内容", Map.of(), ArtifactAuthor.PRD_AUTHOR_AGENT, null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> artifact.append(
                ArtifactFixtures.prd(1, 0), "内容", Map.of(), null, null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Artifact.rehydrate(ID, "project-1", ArtifactType.PRD, null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void nullInputVersionsBecomeEmpty() {
        ArtifactRevision revision = ArtifactRevision.create(
                ArtifactType.EXPERT_MEMO, ArtifactVersion.of(ArtifactType.EXPERT_MEMO, 1, 0), "备忘", null,
                ArtifactAuthor.PRODUCT_EXPERT_AGENT, null, ArtifactFixtures.NOW);

        assertThat(revision.inputVersions()).isEmpty();
    }
}