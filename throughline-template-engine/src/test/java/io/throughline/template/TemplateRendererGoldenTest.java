package io.throughline.template;

import static org.assertj.core.api.Assertions.assertThat;

import io.throughline.artifact.ContentHash;
import io.throughline.artifact.TemplateVersion;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

/**
 * 金样测试：相同输入必须渲染为逐字相同的结构（技术方案 §17）。
 */
class TemplateRendererGoldenTest {

    @Test
    void renderedStandardDocumentMatchesGoldenFile() throws IOException {
        assertThat(TemplateFixtures.standardDocument()).isEqualTo(readGolden());
    }

    @Test
    void goldenFileHashIsStable() throws IOException {
        assertThat(ContentHash.of(TemplateFixtures.standardDocument())).isEqualTo(ContentHash.of(readGolden()));
    }

    @Test
    void normalisingMessyImportReproducesCanonicalDocument() {
        TemplateVersion template = TemplateFixtures.standardTemplate();

        String normalized = ImportNormalizer.normalizeShell(template, TemplateFixtures.messyStandardImport(template));

        assertThat(normalized).isEqualTo(TemplateFixtures.standardDocument());
    }

    private String readGolden() throws IOException {
        try (InputStream input = getClass().getResourceAsStream("/golden/structured-prd.md")) {
            assertThat(input).isNotNull();
            // 金样文件可能被 Windows 检出为 CRLF，比较前统一为 LF
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }
}
