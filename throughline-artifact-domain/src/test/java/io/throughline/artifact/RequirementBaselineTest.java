package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.workflow.FreezeReadiness;
import java.util.List;
import org.junit.jupiter.api.Test;

class RequirementBaselineTest {

    @Test
    void freezableBaselineIsReadyAndCanBeFrozen() {
        RequirementBaseline candidate = ArtifactFixtures.freezableCandidate();

        assertThat(candidate.status()).isEqualTo(RequirementBaseline.Status.CANDIDATE);
        assertThat(candidate.isFreezable()).isTrue();
        assertThat(candidate.freezeReadiness().blockingReasons()).isEmpty();

        RequirementBaseline frozen = candidate.freeze();

        assertThat(frozen.status()).isEqualTo(RequirementBaseline.Status.FROZEN);
        assertThat(frozen.sha256()).isEqualTo(candidate.sha256());
        assertThat(ArtifactFixtures.frozenBaseline().status()).isEqualTo(RequirementBaseline.Status.FROZEN);
    }

    @Test
    void blockingOpenQuestionsPreventFreeze() {
        RequirementBaseline baseline = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.nonGoal("N-1"),
                        ArtifactFixtures.functional("F-1"), ArtifactFixtures.blockingQuestion("Q-1")),
                ArtifactFixtures.NOW);

        FreezeReadiness readiness = baseline.freezeReadiness();

        assertThat(readiness.openBlockingQuestions()).isEqualTo(1);
        assertThat(baseline.isFreezable()).isFalse();
        assertThatThrownBy(baseline::freeze)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("阻塞级需求问题");
    }

    @Test
    void nonBlockingOpenQuestionDoesNotPreventFreeze() {
        RequirementBaseline baseline = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.nonGoal("N-1"),
                        ArtifactFixtures.functional("F-1"), ArtifactFixtures.openQuestion("Q-1")),
                ArtifactFixtures.NOW);

        assertThat(baseline.freezeReadiness().openBlockingQuestions()).isZero();
        assertThat(baseline.isFreezable()).isTrue();
        assertThat(baseline.openItems()).hasSize(1);
    }

    @Test
    void functionalRequirementNeedsAcceptanceOrToBeRefined() {
        RequirementItem noAcceptance = RequirementItem.functional(
                "F-2", "功能", RequirementItem.Source.USER_CONFIRMED, null);
        RequirementItem notVerifiable = RequirementItem.functional(
                "F-3", "功能", RequirementItem.Source.USER_CONFIRMED,
                new RequirementItem.AcceptanceCriterion("模糊描述", false, false));
        RequirementItem toBeRefined = RequirementItem.functional(
                "F-4", "功能", RequirementItem.Source.USER_CONFIRMED,
                new RequirementItem.AcceptanceCriterion("待细化", false, true));
        RequirementBaseline baseline = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.nonGoal("N-1"),
                        ArtifactFixtures.functional("F-1"), noAcceptance, notVerifiable, toBeRefined),
                ArtifactFixtures.NOW);

        assertThat(baseline.freezeReadiness().requirementsWithoutAcceptance()).isEqualTo(2);
        assertThat(baseline.isFreezable()).isFalse();
    }

    @Test
    void scopeAndNonGoalsMustBeRecorded() {
        RequirementBaseline noScope = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0), List.of(ArtifactFixtures.nonGoal("N-1"), ArtifactFixtures.functional("F-1")),
                ArtifactFixtures.NOW);
        RequirementBaseline noNonGoals = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0), List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.functional("F-1")),
                ArtifactFixtures.NOW);

        assertThat(noScope.freezeReadiness().scopeRecorded()).isFalse();
        assertThat(noNonGoals.freezeReadiness().nonGoalsRecorded()).isFalse();
        assertThat(noScope.isFreezable()).isFalse();
        assertThat(noNonGoals.isFreezable()).isFalse();
    }

    @Test
    void baselineWithOnlyInferredItemsIsNotFreezable() {
        RequirementBaseline baseline = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(
                        RequirementItem.inferred("S-1", RequirementItem.Kind.SCOPE, "推测范围"),
                        RequirementItem.inferred("N-1", RequirementItem.Kind.NON_GOAL, "推测非目标"),
                        RequirementItem.functional(
                                "F-1", "推测功能", RequirementItem.Source.AGENT_INFERRED,
                                new RequirementItem.AcceptanceCriterion("可验证", true, false))),
                ArtifactFixtures.NOW);

        assertThat(baseline.freezeReadiness().confirmedAndInferredDistinguishable()).isFalse();
        assertThat(baseline.isFreezable()).isFalse();
        assertThat(baseline.confirmedItems()).isEmpty();
    }

    @Test
    void hashIsIndependentOfItemOrder() {
        RequirementBaseline first = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.nonGoal("N-1"), ArtifactFixtures.functional("F-1")),
                ArtifactFixtures.NOW);
        RequirementBaseline second = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.functional("F-1"), ArtifactFixtures.nonGoal("N-1"), ArtifactFixtures.scope("S-1")),
                ArtifactFixtures.LATER);

        assertThat(second.sha256()).isEqualTo(first.sha256());
        assertThat(second.canonicalContent()).isEqualTo(first.canonicalContent());
    }

    @Test
    void hashChangesWithContent() {
        RequirementBaseline changed = RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 1), ArtifactFixtures.freezableItems(), ArtifactFixtures.NOW);

        assertThat(changed.sha256()).isNotEqualTo(ArtifactFixtures.freezableCandidate().sha256());
    }

    @Test
    void rejectsInvalidBaselines() {
        assertThatThrownBy(() -> RequirementBaseline.candidate(
                ArtifactFixtures.prd(1, 0), ArtifactFixtures.freezableItems(), ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RequirementBaseline.candidate(
                ArtifactFixtures.req(1, 0),
                List.of(ArtifactFixtures.scope("S-1"), ArtifactFixtures.scope("S-1")),
                ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new RequirementBaseline(
                ArtifactFixtures.req(1, 0), RequirementBaseline.Status.CANDIDATE, ArtifactFixtures.freezableItems(),
                ContentHash.of("伪造"), ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RequirementBaseline.candidate(null, ArtifactFixtures.freezableItems(), ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> RequirementBaseline.candidate(ArtifactFixtures.req(1, 0), null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void statusTransitionsAreGuarded() {
        RequirementBaseline candidate = ArtifactFixtures.freezableCandidate();
        RequirementBaseline frozen = candidate.freeze();
        RequirementBaseline superseded = frozen.superseded();

        assertThat(superseded.status()).isEqualTo(RequirementBaseline.Status.SUPERSEDED);
        assertThatThrownBy(frozen::freeze).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(candidate::superseded).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(superseded::superseded).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void itemLookup() {
        RequirementBaseline baseline = ArtifactFixtures.freezableCandidate();

        assertThat(baseline.item("F-1")).isPresent();
        assertThat(baseline.item("X-1")).isEmpty();
        assertThat(baseline.confirmedItems()).hasSize(3);
    }

    @Test
    void requirementItemFactoriesAndFlags() {
        RequirementItem confirmed = RequirementItem.confirmed("G-1", RequirementItem.Kind.GOAL, "目标");
        RequirementItem inferred = RequirementItem.inferred("G-2", RequirementItem.Kind.GOAL, "推测目标");
        RequirementItem blocking = ArtifactFixtures.blockingQuestion("Q-1");
        RequirementItem nonBlocking = ArtifactFixtures.openQuestion("Q-2");

        assertThat(confirmed.source()).isEqualTo(RequirementItem.Source.USER_CONFIRMED);
        assertThat(inferred.source()).isEqualTo(RequirementItem.Source.AGENT_INFERRED);
        assertThat(confirmed.isOpen()).isFalse();
        assertThat(blocking.isOpen()).isTrue();
        assertThat(blocking.blocksFreeze()).isTrue();
        assertThat(nonBlocking.blocksFreeze()).isFalse();
        assertThat(confirmed.isFunctional()).isFalse();
        assertThat(ArtifactFixtures.functional("F-1").isFunctional()).isTrue();
        assertThat(confirmed.hasAcceptance()).isFalse();
        assertThat(ArtifactFixtures.functional("F-1").hasAcceptance()).isTrue();
        assertThat(new RequirementItem.AcceptanceCriterion("待细化", false, true).isSatisfied()).isTrue();
        assertThat(new RequirementItem.AcceptanceCriterion("不可验证", false, false).isSatisfied()).isFalse();
    }

    @Test
    void requirementItemValidatesArguments() {
        assertThatThrownBy(() -> RequirementItem.confirmed(" ", RequirementItem.Kind.GOAL, "目标"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RequirementItem.confirmed("G-1", RequirementItem.Kind.GOAL, " "))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> RequirementItem.confirmed("G-1", null, "目标"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RequirementItem(
                "G-1", RequirementItem.Kind.GOAL, "目标", null, null, false, false))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new RequirementItem.AcceptanceCriterion(" ", true, false))
                .isInstanceOf(IllegalArgumentException.class);
    }
}