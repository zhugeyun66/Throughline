package io.throughline.observability;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class SensitiveDataMaskerTest {

    @Test
    void masksSecretsTokensEmailsPhonesAndIdCards() {
        String raw = "password=abc123 token: xyz Authorization: Bearer abc.def.ghi "
                + "api_key=\"sk-live-123\" email alice@example.com phone 13812345678 id 110105199001011234";

        String masked = SensitiveDataMasker.mask(raw);

        assertThat(masked)
                .doesNotContain("abc123", "xyz", "abc.def.ghi", "sk-live-123", "alice@example.com",
                        "13812345678", "110105199001011234")
                .contains("password=***", "token: ***", "Authorization: Bearer ***", "***@***", "***");
        assertThat(SensitiveDataMasker.mask(masked)).isEqualTo(masked);
    }

    @Test
    void leavesNormalTextAndNullUntouched() {
        String text = "任务 3 次重试后成功，耗时 1200ms，版本 PRD-v1.1";
        assertThat(SensitiveDataMasker.mask(text)).isEqualTo(text);
        assertThat(SensitiveDataMasker.mask(null)).isNull();
        assertThat(SensitiveDataMasker.mask("")).isEmpty();
        assertThat(SensitiveDataMasker.mask("secret_value_without_separator")).isEqualTo("secret_value_without_separator");
    }
}
