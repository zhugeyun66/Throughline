package io.throughline.observability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ObservabilityPropertiesTest {

    @Test
    void defaultsEnableTraceAndRateLimit() {
        ObservabilityProperties properties = new ObservabilityProperties(true, null, null);
        assertThat(properties.enabled()).isTrue();
        assertThat(properties.trace().enabled()).isTrue();
        assertThat(properties.rateLimit().enabled()).isTrue();
        assertThat(properties.rateLimit().requestsPerMinute()).isEqualTo(300);
        assertThat(properties.rateLimit().windowSeconds()).isEqualTo(60);
    }

    @Test
    void validatesRateLimitRanges() {
        assertThatThrownBy(() -> new ObservabilityProperties.RateLimit(true, 0, 60))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ObservabilityProperties.RateLimit(true, 1, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(new ObservabilityProperties.RateLimit(false, 1, 3600).enabled()).isFalse();
    }
}
