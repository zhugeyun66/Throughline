package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.workflow.AcceptanceReadiness;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class AcceptanceEvaluatorTest {

    private static final RequirementBaseline BASELINE = ArtifactFixtures.frozenBaseline();

    private static PrdCoverage fullCoverage() {
        return new PrdCoverage(
                ArtifactFixtures.prd(1, 0),
                Map.of("S-1", Set.of("scope"), "N-1", Set.of("scope"), "F-1", Set.of("functional_requirements")));
    }

    @Test
    void allConditionsMet() {
        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), List.of(), List.of());

        assertThat(readiness.isReady()).isTrue();
        assertThat(readiness.blockingReasons()).isEmpty();
    }

    @Test
    void countsOpenBlockerAndMajorFindings() {
        List<ReviewFinding> findings = List.of(
                ArtifactFixtures.finding("R-1", ReviewFinding.Severity.BLOCKER, ReviewFinding.Type.MISSING_COVERAGE),
                ArtifactFixtures.finding("R-2", ReviewFinding.Severity.MAJOR, ReviewFinding.Type.AMBIGUITY),
                ArtifactFixtures.finding("R-3", ReviewFinding.Severity.MINOR, ReviewFinding.Type.OTHER),
                ArtifactFixtures.finding("R-4", ReviewFinding.Severity.SUGGESTION, ReviewFinding.Type.OTHER));

        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), findings, List.of());

        assertThat(readiness.openBlockerFindings()).isEqualTo(1);
        assertThat(readiness.openMajorFindings()).isEqualTo(1);
        assertThat(readiness.isReady()).isFalse();
    }

    @Test
    void closedFindingsDoNotBlock() {
        List<ReviewFinding> findings = List.of(
                ArtifactFixtures.finding("R-1", ReviewFinding.Severity.BLOCKER, ReviewFinding.Type.MISSING_COVERAGE)
                        .resolve("已补充章节", ArtifactFixtures.LATER),
                ArtifactFixtures.finding("R-2", ReviewFinding.Severity.MAJOR, ReviewFinding.Type.AMBIGUITY)
                        .withdraw("证据不足", ArtifactFixtures.LATER));

        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), findings, List.of());

        assertThat(readiness.openBlockerFindings()).isZero();
        assertThat(readiness.openMajorFindings()).isZero();
    }

    @Test
    void countsUncoveredConfirmedRequirements() {
        PrdCoverage partial = new PrdCoverage(ArtifactFixtures.prd(1, 0), Map.of("S-1", Set.of("scope")));

        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(BASELINE, partial, List.of(), List.of());

        assertThat(readiness.uncoveredConfirmedRequirements()).isEqualTo(2);
    }

    @Test
    void countsUnapprovedScopeAdditionsAndContradictions() {
        List<ReviewFinding> findings = List.of(
                ArtifactFixtures.finding("R-1", ReviewFinding.Severity.MINOR, ReviewFinding.Type.SCOPE_CREEP),
                ArtifactFixtures.finding("R-2", ReviewFinding.Severity.SUGGESTION, ReviewFinding.Type.INCONSISTENCY),
                ArtifactFixtures.finding("R-3", ReviewFinding.Severity.MINOR, ReviewFinding.Type.SCOPE_CREEP)
                        .resolve("已删除新增范围", ArtifactFixtures.LATER));

        AcceptanceReadiness readiness = AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), findings, List.of());

        assertThat(readiness.unapprovedScopeAdditions()).isEqualTo(1);
        assertThat(readiness.unresolvedContradictions()).isEqualTo(1);
    }

    @Test
    void openItemsBlockUnlessUserAcceptedThem() {
        RequirementBaseline withOpenItem = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 0),
                List.of(
                        ArtifactFixtures.scope("S-1"),
                        ArtifactFixtures.nonGoal("N-1"),
                        ArtifactFixtures.functional("F-1"),
                        ArtifactFixtures.openQuestion("Q-1")),
                ArtifactFixtures.NOW);
        PrdCoverage coverage = new PrdCoverage(
                ArtifactFixtures.prd(1, 0),
                Map.of("S-1", Set.of("scope"), "N-1", Set.of("scope"), "F-1", Set.of("functional_requirements")));

        AcceptanceReadiness blocked = AcceptanceEvaluator.evaluate(withOpenItem, coverage, List.of(), List.of());
        AcceptanceReadiness accepted = AcceptanceEvaluator.evaluate(
                withOpenItem,
                coverage,
                List.of(),
                List.of(ArtifactFixtures.approvedOpenItemAcceptance("D-1", "Q-1")));
        AcceptanceReadiness rejected = AcceptanceEvaluator.evaluate(
                withOpenItem,
                coverage,
                List.of(),
                List.of(Decision.pending(
                                "D-2",
                                Decision.Type.OPEN_ITEM_ACCEPTANCE,
                                "接受未决事项不阻塞交付",
                                "已评估风险",
                                Set.of("Q-1"),
                                null,
                                ArtifactFixtures.NOW)
                        .reject(io.throughline.workflow.ActorRole.PRODUCT_DECISION_MAKER, "product-owner",
                                ArtifactFixtures.LATER)));

        assertThat(blocked.blockingOpenItems()).isEqualTo(1);
        assertThat(accepted.blockingOpenItems()).isZero();
        assertThat(rejected.blockingOpenItems()).isEqualTo(1);
    }

    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> AcceptanceEvaluator.evaluate(null, fullCoverage(), List.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AcceptanceEvaluator.evaluate(BASELINE, null, List.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), null, List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> AcceptanceEvaluator.evaluate(BASELINE, fullCoverage(), List.of(), null))
                .isInstanceOf(NullPointerException.class);
    }
}