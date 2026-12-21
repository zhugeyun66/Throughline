package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class ContentHashTest {

    @Test
    void hashIsDeterministic() {
        assertThat(ContentHash.of("PRD 内容")).isEqualTo(ContentHash.of("PRD 内容"));
        assertThat(ContentHash.of("PRD 内容")).isNotEqualTo(ContentHash.of("PRD 内容 "));
    }

    @Test
    void hashMatchesKnownSha256() {
        assertThat(ContentHash.of("").hex())
                .isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
    }

    @Test
    void bytesAndStringProduceSameHash() {
        assertThat(ContentHash.of("内容".getBytes(StandardCharsets.UTF_8))).isEqualTo(ContentHash.of("内容"));
    }

    @Test
    void rejectsInvalidHex() {
        assertThatThrownBy(() -> new ContentHash("abc")).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ContentHash("E3B0C44298FC1C149AFBF4C8996FB92427AE41E4649B934CA495991B7852B855"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ContentHash("z".repeat(64))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ContentHash(null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void rejectsNullContent() {
        assertThatThrownBy(() -> ContentHash.of((String) null)).isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ContentHash.of((byte[]) null)).isInstanceOf(NullPointerException.class);
    }

    @Test
    void toStringReturnsHex() {
        assertThat(ContentHash.of("x").toString()).isEqualTo(ContentHash.of("x").hex());
    }
}