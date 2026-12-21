package io.throughline.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.ContentHash;
import io.throughline.artifact.TemplateVersion;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class TemplateRendererTest {

    @Test
    void rendersCanonicalShellWithAnchors() {
        TemplateVersion template = TemplateFixtures.miniTemplate();

        String markdown = TemplateRenderer.render(template, "示例 PRD", TemplateFixtures.miniContents(template));

        assertThat(markdown).isEqualTo("""
                # 示例 PRD

                ## 文档信息 {#document_info}

                - 模板版本：TPL-v1.0
                - 模板哈希：%s

                ## 功能需求 {#functional_requirements}

                ### F-01 用户登录
                - 编号：F-01
                - 验收：登录成功进入首页

                ## 数据与集成 {#data_integrations}

                不适用：本期不涉及外部系统
                """.formatted(template.sha256().hex()));
    }

    @Test
    void renderingIsDeterministic() {
        TemplateVersion template = TemplateFixtures.standardTemplate();
        Map<String, String> contents = TemplateFixtures.standardContents(template);

        String first = TemplateRenderer.render(template, "示例产品 PRD", contents);
        String second = TemplateRenderer.render(template, "示例产品 PRD", contents);

        assertThat(first).isEqualTo(second);
        assertThat(ContentHash.of(first)).isEqualTo(ContentHash.of(second));
    }

    @Test
    void trimsBlankEdgesAndNormalizesLineEndings() {
        TemplateVersion template = TemplateFixtures.miniTemplate();
        Map<String, String> contents = new LinkedHashMap<>(TemplateFixtures.miniContents(template));
        contents.put("data_integrations", "\n\n不适用：本期不涉及外部系统\r\n\r\n");

        String markdown = TemplateRenderer.render(template, "  示例 PRD  ", contents);

        assertThat(markdown).contains("# 示例 PRD\n");
        assertThat(markdown).contains("## 数据与集成 {#data_integrations}\n\n不适用：本期不涉及外部系统\n");
        assertThat(markdown).doesNotContain("\r");
        assertThat(markdown).doesNotContain("\n\n\n");
    }

    @Test
    void rejectsMissingOrUnknownSections() {
        TemplateVersion template = TemplateFixtures.miniTemplate();
        Map<String, String> missing = new LinkedHashMap<>(TemplateFixtures.miniContents(template));
        missing.remove("data_integrations");
        Map<String, String> unknown = new LinkedHashMap<>(TemplateFixtures.miniContents(template));
        unknown.put("appendix", "附录");

        assertThatThrownBy(() -> TemplateRenderer.render(template, "示例 PRD", missing))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("data_integrations");
        assertThatThrownBy(() -> TemplateRenderer.render(template, "示例 PRD", unknown))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("appendix");
    }

    @Test
    void validatesArguments() {
        TemplateVersion template = TemplateFixtures.miniTemplate();
        Map<String, String> contents = TemplateFixtures.miniContents(template);

        assertThatThrownBy(() -> TemplateRenderer.render(null, "标题", contents))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> TemplateRenderer.render(template, "标题", null))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> TemplateRenderer.render(template, " ", contents))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void titleNormalisation() {
        assertThat(Texts.normalizeTitle("3. 功能需求 {#functional_requirements}")).isEqualTo("功能需求");
        assertThat(Texts.normalizeTitle("3.1 功能需求")).isEqualTo("功能需求");
        assertThat(Texts.normalizeTitle("  功能需求： ")).isEqualTo("功能需求");
        assertThat(Texts.normalizeTitle(null)).isEmpty();
    }
}