package io.throughline.template;

import io.throughline.artifact.TemplateVersion;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 结构化模式渲染（技术方案 §8.3）：平台渲染模板外壳，按 {@code sectionKey} 组装作者返回的章节内容。
 *
 * <p>渲染结果是确定性的：相同输入得到逐字相同的 Markdown。
 */
public final class TemplateRenderer {

    private TemplateRenderer() {
    }

    /**
     * 渲染标准 Markdown。
     *
     * @param template        指定版本的模板包
     * @param documentTitle   文档标题
     * @param sectionContents 章节键到章节内容的映射，必须覆盖模板全部章节且不能有未知章节
     */
    public static String render(TemplateVersion template, String documentTitle, Map<String, String> sectionContents) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(sectionContents, "sectionContents");
        Texts.requireText(documentTitle, "documentTitle");

        Set<String> templateKeys = template.sectionKeys();
        Set<String> unknownKeys = sectionContents.keySet().stream()
                .filter(key -> !templateKeys.contains(key))
                .collect(Collectors.toSet());
        if (!unknownKeys.isEmpty()) {
            throw new IllegalArgumentException("模板 " + template.version() + " 不包含章节：" + unknownKeys);
        }

        Map<String, String> contents = new LinkedHashMap<>(sectionContents);
        StringBuilder builder = new StringBuilder("# ").append(documentTitle.trim()).append('\n');
        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            String content = contents.get(rule.sectionKey());
            if (content == null) {
                throw new IllegalArgumentException("缺少章节内容：" + rule.sectionKey());
            }
            appendSection(builder, rule.title(), rule.sectionKey(), content);
        }
        return Texts.finishDocument(builder);
    }

    static void appendSection(StringBuilder builder, String title, String key, String content) {
        builder.append('\n').append("## ").append(title);
        if (key != null) {
            builder.append(" {#").append(key).append('}');
        }
        builder.append("\n\n").append(Texts.trimBlankEdges(content)).append('\n');
    }
}