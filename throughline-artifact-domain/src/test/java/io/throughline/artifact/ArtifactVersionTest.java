package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ArtifactVersionTest {

    @Test
    void formatsWithTypePrefix() {
        assertThat(ArtifactFixtures.req(1, 0)).hasToString("REQ-v1.0");
        assertThat(ArtifactFixtures.prd(2, 11)).hasToString("PRD-v2.11");
    }

    @Test
    void parseRoundTrips() {
        assertThat(ArtifactVersion.parse("REQ-v1.3")).isEqualTo(ArtifactFixtures.req(1, 3));
        assertThat(ArtifactVersion.parse("REV-v10.0").type()).isEqualTo(ArtifactType.REVIEW_REPORT);
        assertThat(ArtifactVersion.parse("EXP-v0.1").type()).isEqualTo(ArtifactType.EXPERT_MEMO);
    }

    @Test
    void parseRejectsMalformedValues() {
        assertThatThrownBy(() -> ArtifactVersion.parse("REQ-v1")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.parse("XYZ-v1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.parse("REQ-v01.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.parse("req-v1.0")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.parse(" ")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.parse(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void nextVersions() {
        assertThat(ArtifactFixtures.req(1, 0).nextMinor()).isEqualTo(ArtifactFixtures.req(1, 1));
        assertThat(ArtifactFixtures.req(1, 4).nextMajor()).isEqualTo(ArtifactFixtures.req(2, 0));
    }

    @Test
    void orderingWithinSameType() {
        assertThat(ArtifactFixtures.req(1, 1).isAfter(ArtifactFixtures.req(1, 0))).isTrue();
        assertThat(ArtifactFixtures.req(2, 0).isAfter(ArtifactFixtures.req(1, 9))).isTrue();
        assertThat(ArtifactFixtures.req(1, 0).isAfter(ArtifactFixtures.req(1, 0))).isFalse();
        assertThat(ArtifactFixtures.req(1, 0).isAfter(ArtifactFixtures.req(1, 1))).isFalse();
    }

    @Test
    void rejectsCrossTypeComparison() {
        assertThatThrownBy(() -> ArtifactFixtures.req(1, 0).isAfter(ArtifactFixtures.prd(1, 0)))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactFixtures.prd(1, 0).compareTo(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsNegativeNumbersAndNullType() {
        assertThatThrownBy(() -> ArtifactVersion.of(ArtifactType.PRD, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.of(ArtifactType.PRD, 1, -1)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ArtifactVersion.of(null, 1, 0)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void artifactTypeExposesPrefixAndAuthors() {
        assertThat(ArtifactType.REQUIREMENT_BASELINE.versionPrefix()).isEqualTo("REQ");
        assertThat(ArtifactType.PRD.allowedAuthors()).containsExactly(ArtifactAuthor.PRD_AUTHOR_AGENT);
        assertThat(ArtifactType.REQUIREMENT_BASELINE.allowedAuthors())
                .containsExactlyInAnyOrder(ArtifactAuthor.REQUIREMENT_ANALYST_AGENT, ArtifactAuthor.USER);
        assertThat(ArtifactType.byVersionPrefix("REV")).isEqualTo(ArtifactType.REVIEW_REPORT);
        assertThatThrownBy(() -> ArtifactType.byVersionPrefix("NOPE")).isInstanceOf(IllegalArgumentException.class);
    }
}