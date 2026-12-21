package io.throughline.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.TemplateVersion;
import org.junit.jupiter.api.Test;

class ImportNormalizerTest {

    private static final TemplateVersion TEMPLATE = TemplateFixtures.miniTemplate();

    @Test
    void canonicalisesHeadingsAndReordersSectionsWithoutTouchingContent() {
        String imported = """
                # 示例 PRD

                ## 3. 数据与集成

                不适用：本期不涉及外部系统

                ## 功能需求

                ### F-01 用户登录
                - 编号：F-01
                - 验收：登录成功进入首页

                ## 文档信息

                - 模板版本：TPL-v1.0
                - 模板哈希：abc
                """;

        String normalized = ImportNormalizer.normalizeShell(TEMPLATE, imported);

        assertThat(normalized).isEqualTo("""
                # 示例 PRD

                ## 文档信息 {#document_info}

                - 模板版本：TPL-v1.0
                - 模板哈希：abc

                ## 功能需求 {#functional_requirements}

                ### F-01 用户登录
                - 编号：F-01
                - 验收：登录成功进入首页

                ## 数据与集成 {#data_integrations}

                不适用：本期不涉及外部系统
                """);
    }

    @Test
    void anchorsWinOverTitles() {
        String imported = """
                # 示例 PRD

                ## 功能需求 {#data_integrations}

                内容 A

                ## 数据与集成 {#functional_requirements}

                内容 B
                """;

        String normalized = ImportNormalizer.normalizeShell(TEMPLATE, imported);

        assertThat(normalized).contains("## 功能需求 {#functional_requirements}\n\n内容 B");
        assertThat(normalized).contains("## 数据与集成 {#data_integrations}\n\n内容 A");
        assertThat(normalized.indexOf("## 功能需求")).isLessThan(normalized.indexOf("## 数据与集成"));
    }

    @Test
    void keepsUnknownSectionsAtTheEndAndDoesNotInventMissingOnes() {
        String imported = """
                # 示例 PRD

                ## 附录

                补充说明

                ## 功能需求 {#functional_requirements}

                ### F-01 用户登录
                - 编号：F-01
                - 验收：登录成功
                """;

        String normalized = ImportNormalizer.normalizeShell(TEMPLATE, imported);

        assertThat(normalized).contains("## 功能需求 {#functional_requirements}");
        assertThat(normalized).contains("## 附录\n\n补充说明");
        assertThat(normalized).doesNotContain("document_info");
        assertThat(normalized).doesNotContain("data_integrations");
        assertThat(normalized.indexOf("## 附录")).isGreaterThan(normalized.indexOf("## 功能需求"));
    }

    @Test
    void normalisingIsIdempotent() {
        String imported = """
                # 示例 PRD

                ## 2 功能需求

                ### F-01 用户登录
                - 编号：F-01
                - 验收：登录成功

                ## 1. 文档信息 {#document_info}

                - 模板版本：TPL-v1.0
                - 模板哈希：abc
                """;

        String once = ImportNormalizer.normalizeShell(TEMPLATE, imported);
        String twice = ImportNormalizer.normalizeShell(TEMPLATE, once);

        assertThat(twice).isEqualTo(once);
    }

    @Test
    void documentWithoutTitleKeepsNoTitle() {
        String normalized = ImportNormalizer.normalizeShell(TEMPLATE, "## 功能需求 {#functional_requirements}\n\n正文\n");

        assertThat(normalized).startsWith("## 功能需求 {#functional_requirements}");
    }

    @Test
    void normalisingRenderedDocumentIsStable() {
        String rendered = TemplateFixtures.miniDocument();

        assertThat(ImportNormalizer.normalizeShell(TEMPLATE, rendered)).isEqualTo(rendered);
    }

@Test
    void entryTitleIsNotMatchedAsTemplateSection() {
        String imported = """
                # 示例 PRD

                ## 功能需求 {#functional_requirements}

                ### 范围边界

                - 编号：F-01
                """;

        String normalized = ImportNormalizer.normalizeShell(TEMPLATE, imported);

        assertThat(normalized).contains("### 范围边界");
        assertThat(normalized).doesNotContain("{#scope}");
    }
    @Test
    void validatesArguments() {
        assertThatThrownBy(() -> ImportNormalizer.normalizeShell(null, "正文"))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> ImportNormalizer.normalizeShell(TEMPLATE, null))
                .isInstanceOf(NullPointerException.class);
    }
}