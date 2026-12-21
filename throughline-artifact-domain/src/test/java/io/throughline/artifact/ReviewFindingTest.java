package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ReviewFindingTest {

    private static ReviewFinding blocker() {
        return ArtifactFixtures.finding("R-1", ReviewFinding.Severity.BLOCKER, ReviewFinding.Type.MISSING_COVERAGE);
    }

    @Test
    void openFindingFields() {
        ReviewFinding finding = blocker();

        assertThat(finding.findingId()).isEqualTo("R-1");
        assertThat(finding.status()).isEqualTo(ReviewFinding.Status.OPEN);
        assertThat(finding.severity()).isEqualTo(ReviewFinding.Severity.BLOCKER);
        assertThat(finding.relatedRequirementIds()).containsExactly("F-1");
        assertThat(finding.prdEvidence()).isEqualTo("PRD §3.2 段落");
        assertThat(finding.resolution()).isNull();
        assertThat(finding.requiresEvidence()).isTrue();
        assertThat(finding.blocksAcceptance()).isTrue();
        assertThat(finding.isOpen()).isTrue();
        assertThat(finding.createdAt()).isEqualTo(ArtifactFixtures.NOW);
        assertThat(finding.updatedAt()).isEqualTo(ArtifactFixtures.NOW);
    }

    @Test
    void onlyBlockerAndMajorBlockAcceptance() {
        assertThat(ArtifactFixtures.finding("R-2", ReviewFinding.Severity.MAJOR, ReviewFinding.Type.AMBIGUITY)
                .blocksAcceptance()).isTrue();
        assertThat(ArtifactFixtures.finding("R-3", ReviewFinding.Severity.MINOR, ReviewFinding.Type.OTHER)
                .blocksAcceptance()).isFalse();
        assertThat(ArtifactFixtures.finding("R-4", ReviewFinding.Severity.SUGGESTION, ReviewFinding.Type.OTHER)
                .blocksAcceptance()).isFalse();
    }

    @Test
    void blockerAndMajorRequireEvidence() {
        assertThatThrownBy(() -> ReviewFinding.open(
                "R-1", ReviewFinding.Type.OTHER, ReviewFinding.Severity.BLOCKER, Set.of(), " ",
                "问题说明", "建议", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewFinding.open(
                "R-1", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MAJOR, Set.of(), null,
                "问题说明", "建议", ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);

        ReviewFinding minor = ReviewFinding.open(
                "R-2", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MINOR, null, null,
                "问题说明", "建议", ArtifactFixtures.NOW);
        assertThat(minor.relatedRequirementIds()).isEmpty();
        assertThat(minor.prdEvidence()).isNull();
    }

    @Test
    void statusTransitions() {
        ReviewFinding accepted = blocker().acceptForRevision(ArtifactFixtures.LATER);
        assertThat(accepted.status()).isEqualTo(ReviewFinding.Status.ACCEPTED_FOR_REVISION);
        assertThat(accepted.updatedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(accepted.createdAt()).isEqualTo(ArtifactFixtures.NOW);

        ReviewFinding disputed = accepted.dispute("PRD §4.1 已覆盖该规则", ArtifactFixtures.LATER);
        assertThat(disputed.status()).isEqualTo(ReviewFinding.Status.DISPUTED);
        assertThat(disputed.resolution()).isEqualTo("PRD §4.1 已覆盖该规则");

        ReviewFinding escalated = disputed.escalate(ArtifactFixtures.LATER);
        assertThat(escalated.status()).isEqualTo(ReviewFinding.Status.ESCALATED_TO_USER);

        ReviewFinding resolved = escalated.resolve("已补充异常分支", ArtifactFixtures.LATER);
        assertThat(resolved.status()).isEqualTo(ReviewFinding.Status.RESOLVED);
        assertThat(resolved.isOpen()).isFalse();
        assertThat(resolved.blocksAcceptance()).isFalse();

        ReviewFinding withdrawn = blocker().withdraw("证据不成立", ArtifactFixtures.LATER);
        assertThat(withdrawn.status()).isEqualTo(ReviewFinding.Status.WITHDRAWN);
        assertThat(withdrawn.isOpen()).isFalse();
    }

    @Test
    void closedFindingsRejectFurtherTransitions() {
        ReviewFinding resolved = blocker().resolve("已修复", ArtifactFixtures.LATER);
        ReviewFinding withdrawn = blocker().withdraw("撤回", ArtifactFixtures.LATER);

        assertThatThrownBy(() -> resolved.acceptForRevision(ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> resolved.resolve("再次关闭", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> withdrawn.escalate(ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void transitionsRequireReasons() {
        ReviewFinding finding = blocker();

        assertThatThrownBy(() -> finding.resolve(" ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> finding.dispute(" ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> finding.withdraw(null, ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> finding.resolve("已修复", null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> ReviewFinding.open(
                " ", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MINOR, Set.of(), null, "说明", null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewFinding.open(
                "R-1", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MINOR, Set.of(), null, " ", null,
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> ReviewFinding.open(
                "R-1", null, ReviewFinding.Severity.MINOR, Set.of(), null, "说明", null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReviewFinding(
                "R-1", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MINOR, Set.of(), null, "说明", null,
                ReviewFinding.Status.RESOLVED, null, ArtifactFixtures.NOW, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewFinding(
                "R-1", ReviewFinding.Type.OTHER, ReviewFinding.Severity.MINOR, Set.of(), null, "说明", null,
                ReviewFinding.Status.OPEN, null, null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
    }
}