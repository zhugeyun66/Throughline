package io.throughline.workflow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class WorkflowPolicyTest {

    @Test
    void defaultsMatchDesign() {
        WorkflowPolicy policy = WorkflowPolicy.defaults();

        assertThat(policy.maxAutoRevisionRounds()).isEqualTo(3);
        assertThat(policy.maxAutoConsultations()).isEqualTo(2);
        assertThat(policy.maxOnDemandConsultations()).isEqualTo(5);
        assertThat(policy.maxDraftFixAttempts()).isEqualTo(3);
        assertThat(policy.maxRevisionFixAttempts()).isEqualTo(3);
        assertThat(policy.maxFailureRetries()).isEqualTo(3);
    }

    @Test
    void rejectsInvalidLimits() {
        assertThatThrownBy(() -> new WorkflowPolicy(0, 2, 5, 3, 3, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowPolicy(3, -1, 5, 3, 3, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowPolicy(3, 2, -1, 3, 3, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowPolicy(3, 2, 5, 0, 3, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowPolicy(3, 2, 5, 3, 0, 3)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new WorkflowPolicy(3, 2, 5, 3, 3, -1)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void automaticRetryCanBeDisabled() {
        WorkflowPolicy policy = new WorkflowPolicy(3, 2, 5, 3, 3, 0);

        assertThat(policy.maxFailureRetries()).isZero();
    }
}