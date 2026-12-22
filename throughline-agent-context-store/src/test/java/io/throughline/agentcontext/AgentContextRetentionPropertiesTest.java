package io.throughline.agentcontext;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AgentContextRetentionPropertiesTest {

    @Test
    void appliesDefaultsAndValidatesBounds() {
        AgentContextRetentionProperties defaults = new AgentContextRetentionProperties(true, null, null, null, "");
        assertThat(defaults.retentionDays()).isEqualTo(30);
        assertThat(defaults.batchSize()).isEqualTo(100);
        AgentContextRetentionProperties explicit = new AgentContextRetentionProperties(true, 30, 100, null, "");
        assertThat(explicit.interval()).isEqualTo("PT1H");
        assertThat(explicit.initialDelay()).isEqualTo("PT1H");
        assertThatThrownBy(() -> new AgentContextRetentionProperties(true, 0, 100, null, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AgentContextRetentionProperties(true, 30, 0, null, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
