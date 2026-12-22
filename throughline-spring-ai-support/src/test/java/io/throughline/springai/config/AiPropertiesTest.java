package io.throughline.springai.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class AiPropertiesTest {

    @Test
    void defaultsAreDisabledAndNestedRecordsUseSafeDefaults() {
        AiProperties properties = new AiProperties(false, null, null, null, null);

        assertThat(properties.enabled()).isFalse();
        assertThat(properties.model().enabled()).isFalse();
        assertThat(properties.model().promptPricePer1kTokens()).isZero();
        assertThat(properties.rag().enabled()).isFalse();
        assertThat(properties.rag().vectorStore()).isEqualTo("pgvector");
        assertThat(properties.rag().topK()).isEqualTo(5);
        assertThat(properties.rag().chunkOverlap()).isEqualTo(80);
        assertThat(properties.tools().enabled()).isFalse();
        assertThat(properties.tools().rateLimitPerMinute()).isEqualTo(60);
        assertThat(properties.observation().enabled()).isTrue();
    }

    @Test
    void validatesNestedRangesAndNormalisesVectorStore() {
        AiProperties ok = new AiProperties(
                true,
                new AiProperties.Model(true, 0.01, 0.02),
                new AiProperties.Rag(true, " SIMPLE ", 3, 0.2, 60, 10, 10, 128),
                new AiProperties.Tools(true, 5, 30),
                new AiProperties.Observation(false));
        assertThat(ok.rag().vectorStore()).isEqualTo("simple");

        assertThatThrownBy(() -> new AiProperties.Model(true, -1, 0)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "other", 3, 0.2, 60, 10, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 0, 0.2, 60, 10, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 51, 0.2, 60, 10, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 1.1, 60, 10, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, -0.1, 60, 10, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 0.2, 10, 1, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 0.2, 8001, 1, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 0.2, 60, 60, 10, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 0.2, 60, 10, 2, 128))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Rag(true, "simple", 3, 0.2, 60, 10, 10, 0))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Tools(true, 0, 30)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new AiProperties.Tools(true, 1, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
