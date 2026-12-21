package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ReadinessTest {

    @Test
    void freezeReadinessReadyHasNoBlockingReasons() {
        assertThat(FreezeReadiness.ready().isReady()).isTrue();
        assertThat(FreezeReadiness.ready().blockingReasons()).isEmpty();
    }

    @Test
    void freezeReadinessReportsEveryBlockingReason() {
        FreezeReadiness readiness = new FreezeReadiness(2, 3, false, false, false);

        assertThat(readiness.isReady()).isFalse();
        assertThat(readiness.blockingReasons()).hasSize(5);
        assertThat(readiness.blockingReasons().get(0)).contains("阻塞级需求问题");
    }

    @Test
    void freezeReadinessRejectsNegativeCounts() {
        assertThatThrownBy(() -> new FreezeReadiness(-1, 0, true, true, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new FreezeReadiness(0, -1, true, true, true))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void acceptanceReadinessReadyHasNoBlockingReasons() {
        assertThat(AcceptanceReadiness.ready().isReady()).isTrue();
        assertThat(AcceptanceReadiness.ready().blockingReasons()).isEmpty();
    }

    @Test
    void acceptanceReadinessReportsEveryBlockingReason() {
        AcceptanceReadiness readiness = new AcceptanceReadiness(1, 1, 1, 1, 1, 1);

        assertThat(readiness.isReady()).isFalse();
        assertThat(readiness.blockingReasons()).hasSize(6);
    }

    @Test
    void acceptanceReadinessRejectsNegativeCounts() {
        assertThatThrownBy(() -> new AcceptanceReadiness(-1, 0, 0, 0, 0, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AcceptanceReadiness(0, 0, 0, 0, 0, -1))
                .isInstanceOf(IllegalArgumentException.class);
    }
}