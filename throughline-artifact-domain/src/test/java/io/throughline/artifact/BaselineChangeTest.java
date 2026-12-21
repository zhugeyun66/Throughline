package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.workflow.FreezeReadiness;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class BaselineChangeTest {

    private static final RequirementItem SCOPE = ArtifactFixtures.scope("S-1");
    private static final RequirementItem NON_GOAL = ArtifactFixtures.nonGoal("N-1");
    private static final RequirementItem F1 = ArtifactFixtures.functional("F-1");

    @Test
    void detectsAddedModifiedAndRemovedItems() {
        RequirementBaseline from = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 0), List.of(SCOPE, NON_GOAL, F1), ArtifactFixtures.NOW);
        RequirementItem changedF1 = RequirementItem.functional(
                "F-1", "功能：调整后", RequirementItem.Source.USER_CONFIRMED,
                new RequirementItem.AcceptanceCriterion("可验证的验收条件", true, false));
        RequirementItem added = ArtifactFixtures.functional("F-2");
        RequirementBaseline to = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 1), List.of(SCOPE, changedF1, added, ArtifactFixtures.nonGoal("N-2")), ArtifactFixtures.LATER);

        BaselineChange change = BaselineChange.between(from, to, "新增导出能力", ArtifactFixtures.LATER);

        assertThat(change.fromVersion()).isEqualTo(ArtifactFixtures.req(1, 0));
        assertThat(change.toVersion()).isEqualTo(ArtifactFixtures.req(1, 1));
        assertThat(change.reason()).isEqualTo("新增导出能力");
        assertThat(change.itemChanges()).extracting(BaselineChange.RequirementItemChange::type)
                .containsExactlyInAnyOrder(
                        BaselineChange.ChangeType.ADDED,
                        BaselineChange.ChangeType.ADDED,
                        BaselineChange.ChangeType.MODIFIED,
                        BaselineChange.ChangeType.REMOVED);
        assertThat(change.changedItemIds()).containsExactlyInAnyOrder("F-1", "F-2", "N-1", "N-2");
        assertThat(change.isEmpty()).isFalse();
    }

    @Test
    void identicalBaselinesProduceEmptyChange() {
        RequirementBaseline from = ArtifactFixtures.frozenBaseline();
        RequirementBaseline to = RequirementBaseline.frozen(ArtifactFixtures.req(1, 1), ArtifactFixtures.freezableItems(),
                ArtifactFixtures.LATER);

        BaselineChange change = BaselineChange.between(from, to, "无内容变化", ArtifactFixtures.LATER);

        assertThat(change.isEmpty()).isTrue();
        assertThat(change.changedItemIds()).isEmpty();
    }

    @Test
    void changeRequiresReasonAndIncreasingVersion() {
        RequirementBaseline from = ArtifactFixtures.frozenBaseline();
        RequirementBaseline to = RequirementBaseline.frozen(ArtifactFixtures.req(1, 1), ArtifactFixtures.freezableItems(),
                ArtifactFixtures.LATER);

        assertThatThrownBy(() -> BaselineChange.between(from, to, " ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BaselineChange.between(to, from, "版本倒退", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> BaselineChange.between(null, to, "原因", ArtifactFixtures.LATER))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void itemChangeValidatesTypeSpecificPayload() {
        assertThatThrownBy(() -> new BaselineChange.RequirementItemChange(
                BaselineChange.ChangeType.ADDED, "F-1", null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BaselineChange.RequirementItemChange(
                BaselineChange.ChangeType.REMOVED, "F-1", null, F1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BaselineChange.RequirementItemChange(
                BaselineChange.ChangeType.MODIFIED, "F-1", F1, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BaselineChange.RequirementItemChange(
                BaselineChange.ChangeType.MODIFIED, " ", F1, F1))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new BaselineChange.RequirementItemChange(
                null, "F-1", F1, F1))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void changeValidatesArguments() {
        assertThatThrownBy(() -> new BaselineChange(
                null, ArtifactFixtures.req(1, 1), List.of(), "原因", ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChange(
                ArtifactFixtures.req(1, 0), null, List.of(), "原因", ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChange(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), null, "原因", ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChange(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), List.of(), "原因", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void coverageAndImpactAnalysis() {
        RequirementBaseline from = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 0), List.of(SCOPE, NON_GOAL, F1), ArtifactFixtures.NOW);
        RequirementBaseline to = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 1), List.of(SCOPE, NON_GOAL, F1, ArtifactFixtures.functional("F-2")),
                ArtifactFixtures.LATER);
        BaselineChange change = BaselineChange.between(from, to, "新增功能", ArtifactFixtures.LATER);
        PrdCoverage coverage = new PrdCoverage(
                ArtifactFixtures.prd(1, 0),
                java.util.Map.of(
                        "F-1", Set.of("functional_requirements", "exceptions_boundaries"),
                        "S-1", Set.of("scope")));

        BaselineChangeImpact impact = BaselineChangeImpact.analyze(change, coverage);

        assertThat(impact.fromVersion()).isEqualTo(ArtifactFixtures.req(1, 0));
        assertThat(impact.toVersion()).isEqualTo(ArtifactFixtures.req(1, 1));
        assertThat(impact.impactedRequirementIds()).containsExactly("F-2");
        assertThat(impact.sectionsToRevisit()).isEmpty();
        assertThat(impact.requiresPrdRevalidation()).isTrue();
    }

    @Test
    void impactListsSectionsOfChangedRequirements() {
        RequirementBaseline from = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 0), List.of(SCOPE, NON_GOAL, F1), ArtifactFixtures.NOW);
        RequirementItem changedF1 = RequirementItem.functional(
                "F-1", "功能：调整后", RequirementItem.Source.USER_CONFIRMED,
                new RequirementItem.AcceptanceCriterion("可验证的验收条件", true, false));
        RequirementBaseline to = RequirementBaseline.frozen(
                ArtifactFixtures.req(1, 1), List.of(SCOPE, NON_GOAL, changedF1), ArtifactFixtures.LATER);
        BaselineChange change = BaselineChange.between(from, to, "调整功能", ArtifactFixtures.LATER);
        PrdCoverage coverage = new PrdCoverage(
                ArtifactFixtures.prd(1, 0),
                java.util.Map.of("F-1", Set.of("functional_requirements", "exceptions_boundaries")));

        BaselineChangeImpact impact = BaselineChangeImpact.analyze(change, coverage);

        assertThat(impact.impactedRequirementIds()).containsExactly("F-1");
        assertThat(impact.sectionsToRevisit()).containsExactlyInAnyOrder("functional_requirements", "exceptions_boundaries");
    }

    @Test
    void emptyChangeDoesNotRequireRevalidation() {
        BaselineChange change = new BaselineChange(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), List.of(), "仅版本号变化", ArtifactFixtures.NOW);

        BaselineChangeImpact impact = BaselineChangeImpact.analyze(change, PrdCoverage.empty(ArtifactFixtures.prd(1, 0)));

        assertThat(impact.requiresPrdRevalidation()).isFalse();
        assertThat(impact.impactedRequirementIds()).isEmpty();
    }

    @Test
    void coverageValidatesArguments() {
        assertThatThrownBy(() -> new PrdCoverage(ArtifactFixtures.req(1, 0), java.util.Map.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrdCoverage(ArtifactFixtures.prd(1, 0), java.util.Map.of(" ", Set.of("scope"))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrdCoverage(ArtifactFixtures.prd(1, 0), java.util.Map.of("F-1", Set.of(" "))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new PrdCoverage(null, java.util.Map.of())).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new PrdCoverage(ArtifactFixtures.prd(1, 0), null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void coverageQueries() {
        PrdCoverage coverage = new PrdCoverage(
                ArtifactFixtures.prd(1, 0), java.util.Map.of("F-1", Set.of("functional_requirements")));

        assertThat(coverage.covers("F-1")).isTrue();
        assertThat(coverage.covers("F-2")).isFalse();
        assertThat(coverage.sectionsOf("F-1")).containsExactly("functional_requirements");
        assertThat(coverage.sectionsOf("F-2")).isEmpty();
        assertThat(coverage.coveredRequirementIds()).containsExactly("F-1");
        assertThat(PrdCoverage.empty(ArtifactFixtures.prd(1, 0)).coveredRequirementIds()).isEmpty();
    }

    @Test
    void impactValidatesArguments() {
        BaselineChange change = new BaselineChange(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), List.of(), "原因", ArtifactFixtures.NOW);

        assertThatThrownBy(() -> BaselineChangeImpact.analyze(null, PrdCoverage.empty(ArtifactFixtures.prd(1, 0))))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> BaselineChangeImpact.analyze(change, null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChangeImpact(
                null, ArtifactFixtures.req(1, 1), Set.of(), Set.of(), true))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChangeImpact(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), null, Set.of(), true))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new BaselineChangeImpact(
                ArtifactFixtures.req(1, 0), ArtifactFixtures.req(1, 1), Set.of(), null, true))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void freezeReadinessIsWorkflowValueObject() {
        FreezeReadiness readiness = ArtifactFixtures.freezableCandidate().freezeReadiness();

        assertThat(readiness.isReady()).isTrue();
        assertThat(readiness.openBlockingQuestions()).isZero();
    }
}