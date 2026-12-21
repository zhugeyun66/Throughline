package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.workflow.ActorRole;
import java.util.Set;
import org.junit.jupiter.api.Test;

class DecisionTest {

    private static Decision pending(Decision.Type type) {
        return Decision.pending("D-1", type, "决策摘要", "决策理由", Set.of("F-1"), null, ArtifactFixtures.NOW);
    }

    @Test
    void pendingDecisionHasNoDecider() {
        Decision decision = pending(Decision.Type.DISPUTE_RULING);

        assertThat(decision.status()).isEqualTo(Decision.Status.PENDING);
        assertThat(decision.isApproved()).isFalse();
        assertThat(decision.decidedBy()).isNull();
        assertThat(decision.decidedByRole()).isNull();
        assertThat(decision.decidedAt()).isNull();
        assertThat(decision.relatedRequirementIds()).containsExactly("F-1");
        assertThat(decision.relatedConsultationId()).isNull();
        assertThat(decision.createdAt()).isEqualTo(ArtifactFixtures.NOW);
    }

    @Test
    void approveAndReject() {
        Decision approved = pending(Decision.Type.DISPUTE_RULING)
                .approve(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER);
        Decision rejected = pending(Decision.Type.DISPUTE_RULING)
                .reject(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER);

        assertThat(approved.status()).isEqualTo(Decision.Status.APPROVED);
        assertThat(approved.isApproved()).isTrue();
        assertThat(approved.decidedBy()).isEqualTo("member-1");
        assertThat(approved.decidedByRole()).isEqualTo(ActorRole.PROJECT_MEMBER);
        assertThat(approved.decidedAt()).isEqualTo(ArtifactFixtures.LATER);
        assertThat(rejected.status()).isEqualTo(Decision.Status.REJECTED);
        assertThat(rejected.isApproved()).isFalse();
    }

    @Test
    void highPrivilegeDecisionsRequireProductDecisionMaker() {
        for (Decision.Type type : Set.of(
                Decision.Type.BASELINE_CHANGE, Decision.Type.SCOPE_ADDITION, Decision.Type.RISK_ACCEPTANCE)) {
            Decision decision = pending(type);

            assertThat(decision.isHighPrivilege()).isTrue();
            assertThatThrownBy(() -> decision.approve(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER))
                    .isInstanceOf(IllegalArgumentException.class);
            assertThat(decision.approve(ActorRole.PRODUCT_DECISION_MAKER, "product-owner", ArtifactFixtures.LATER)
                    .isApproved()).isTrue();
        }

        assertThat(pending(Decision.Type.DISPUTE_RULING).isHighPrivilege()).isFalse();
        assertThat(pending(Decision.Type.EXPERT_ADVICE).isHighPrivilege()).isFalse();
        assertThat(pending(Decision.Type.OPEN_ITEM_ACCEPTANCE).isHighPrivilege()).isFalse();
    }

    @Test
    void decisionIsFinalOnceMade() {
        Decision approved = pending(Decision.Type.DISPUTE_RULING)
                .approve(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER);

        assertThatThrownBy(() -> approved.reject(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> approved.approve(ActorRole.PROJECT_MEMBER, "member-1", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void validatesArguments() {
        Decision decision = pending(Decision.Type.DISPUTE_RULING);

        assertThatThrownBy(() -> decision.approve(null, "member-1", ArtifactFixtures.LATER))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> decision.approve(ActorRole.PROJECT_MEMBER, " ", ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> decision.approve(ActorRole.PROJECT_MEMBER, "member-1", null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> Decision.pending(
                " ", Decision.Type.DISPUTE_RULING, "摘要", null, null, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Decision.pending(
                "D-1", Decision.Type.DISPUTE_RULING, " ", null, null, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Decision.pending(
                "D-1", null, "摘要", null, null, null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new Decision(
                "D-1", Decision.Type.DISPUTE_RULING, "摘要", null, Set.of(), null, Decision.Status.APPROVED,
                null, ActorRole.PROJECT_MEMBER, ArtifactFixtures.NOW, ArtifactFixtures.LATER))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new Decision(
                "D-1", Decision.Type.DISPUTE_RULING, "摘要", null, Set.of(), null, Decision.Status.APPROVED,
                "member-1", null, ArtifactFixtures.NOW, ArtifactFixtures.LATER))
                .isInstanceOf(NullPointerException.class);
    }
}