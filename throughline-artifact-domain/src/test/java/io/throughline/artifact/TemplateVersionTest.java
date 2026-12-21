package io.throughline.artifact;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class TemplateVersionTest {

    private static final TemplateVersion.SectionRule DOC_INFO = new TemplateVersion.SectionRule(
            "document_info", "文档信息", TemplateVersion.SectionRequirement.REQUIRED, 0, null,
            List.of("version", "status"));
    private static final TemplateVersion.SectionRule SCOPE = new TemplateVersion.SectionRule(
            "scope", "范围边界", TemplateVersion.SectionRequirement.REQUIRED, 1, null, List.of());
    private static final TemplateVersion.SectionRule DATA = new TemplateVersion.SectionRule(
            "data_integrations", "数据与集成", TemplateVersion.SectionRequirement.CONDITIONAL, 2, "涉及外部系统时",
            List.of());
    private static final TemplateVersion.SectionRule APPENDIX = new TemplateVersion.SectionRule(
            "appendix", "附录", TemplateVersion.SectionRequirement.OPTIONAL, 3, null, List.of());

    private static List<TemplateVersion.SectionRule> rules() {
        return List.of(SCOPE, APPENDIX, DOC_INFO, DATA);
    }

    private static TemplateVersion publish(List<TemplateVersion.SectionRule> rules) {
        return TemplateVersion.publish(
                "prd-standard", "TPL-v1.0", "# 骨架", rules, "写作规范", "示例 PRD",
                List.of("必备章节齐全"), "首次发布", null, ArtifactFixtures.NOW);
    }

    @Test
    void publishComputesDeterministicHash() {
        TemplateVersion first = publish(rules());
        TemplateVersion second = publish(rules());
        TemplateVersion changed = TemplateVersion.publish(
                "prd-standard", "TPL-v1.0", "# 骨架（调整）", rules(), "写作规范", "示例 PRD",
                List.of("必备章节齐全"), "首次发布", null, ArtifactFixtures.NOW);

        assertThat(first.sha256()).isEqualTo(second.sha256());
        assertThat(changed.sha256()).isNotEqualTo(first.sha256());
        assertThat(first.templateId()).isEqualTo("prd-standard");
        assertThat(first.version()).isEqualTo("TPL-v1.0");
        assertThat(first.changeNote()).isEqualTo("首次发布");
        assertThat(first.supersedesVersion()).isNull();
        assertThat(first.publishedAt()).isEqualTo(ArtifactFixtures.NOW);
    }

    @Test
    void hashIgnoresRuleDeclarationOrder() {
        TemplateVersion a = publish(List.of(DOC_INFO, SCOPE, DATA, APPENDIX));
        TemplateVersion b = publish(List.of(APPENDIX, DATA, SCOPE, DOC_INFO));

        assertThat(b.sha256()).isEqualTo(a.sha256());
    }

    @Test
    void sectionQueries() {
        TemplateVersion template = publish(rules());

        assertThat(template.orderedSections()).containsExactly(DOC_INFO, SCOPE, DATA, APPENDIX);
        assertThat(template.requiredSections()).containsExactlyInAnyOrder(DOC_INFO, SCOPE);
        assertThat(template.sectionRule("scope")).contains(SCOPE);
        assertThat(template.sectionRule("missing")).isEmpty();
        assertThat(template.sectionKeys()).containsExactlyInAnyOrder(
                "document_info", "scope", "data_integrations", "appendix");
    }

    @Test
    void rejectsInvalidTemplates() {
        assertThatThrownBy(() -> publish(List.of())).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> publish(List.of(DOC_INFO, DOC_INFO))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> publish(List.of(
                        DOC_INFO,
                        new TemplateVersion.SectionRule(
                                "scope", "范围边界", TemplateVersion.SectionRequirement.REQUIRED, 0, null, List.of()))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> publish(List.of(APPENDIX))).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TemplateVersion.publish(
                " ", "TPL-v1.0", "# 骨架", rules(), "规范", "示例", List.of(), null, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TemplateVersion.publish(
                "prd-standard", " ", "# 骨架", rules(), "规范", "示例", List.of(), null, null, ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TemplateVersion(
                "prd-standard", "TPL-v1.0", "# 骨架", rules(), "规范", "示例", List.of(), null, null,
                ContentHash.of("伪造"), ArtifactFixtures.NOW))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TemplateVersion.publish(
                "prd-standard", "TPL-v1.0", "# 骨架", null, "规范", "示例", List.of(), null, null, ArtifactFixtures.NOW))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void sectionRuleValidatesArguments() {
        assertThatThrownBy(() -> new TemplateVersion.SectionRule(
                " ", "标题", TemplateVersion.SectionRequirement.REQUIRED, 0, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TemplateVersion.SectionRule(
                "key", " ", TemplateVersion.SectionRequirement.REQUIRED, 0, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TemplateVersion.SectionRule(
                "key", "标题", TemplateVersion.SectionRequirement.REQUIRED, -1, null, List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TemplateVersion.SectionRule(
                "key", "标题", TemplateVersion.SectionRequirement.CONDITIONAL, 0, " ", List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new TemplateVersion.SectionRule(
                "key", "标题", null, 0, null, List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThat(new TemplateVersion.SectionRule(
                "key", "标题", TemplateVersion.SectionRequirement.OPTIONAL, 0, null, null).requiredFields())
                .isEmpty();
    }

    @Test
    void templateIsImmutableAfterPublish() {
        List<String> mutableFields = new ArrayList<>(List.of("version"));
        TemplateVersion.SectionRule rule = new TemplateVersion.SectionRule(
                "document_info", "文档信息", TemplateVersion.SectionRequirement.REQUIRED, 0, null, mutableFields);
        List<TemplateVersion.SectionRule> mutableRules = new ArrayList<>(List.of(rule, SCOPE, DATA, APPENDIX));

        TemplateVersion template = publish(mutableRules);
        mutableRules.add(APPENDIX);
        mutableFields.add("status");

        assertThat(template.sectionRules()).hasSize(4);
        assertThat(template.sectionRule("document_info").orElseThrow().requiredFields()).containsExactly("version");
    }

    @Test
    void supersedesVersionIsRetained() {
        TemplateVersion upgraded = TemplateVersion.publish(
                "prd-standard", "TPL-v2.0", "# 骨架", rules(), "规范", "示例", List.of(), "升级", "TPL-v1.0",
                ArtifactFixtures.LATER);

        assertThat(upgraded.supersedesVersion()).isEqualTo("TPL-v1.0");
    }
}