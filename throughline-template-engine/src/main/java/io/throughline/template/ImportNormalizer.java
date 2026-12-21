package io.throughline.template;

import io.throughline.artifact.TemplateVersion;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 导入模式外壳规范化（技术方案 §8.3）：只规范化标题、锚点、层级与章节顺序，不改写作者的业务内容。
 *
 * <p>缺失的章节不会被补齐，未知章节保留在末尾并由校验器报告；正文内容原样移动。
 */
public final class ImportNormalizer {

    private ImportNormalizer() {
    }

    /**
     * 规范化导入的 Markdown。
     *
     * @param template 指定版本的模板包
     * @param markdown 作者返回的 Markdown
     * @return 外壳规范化后的 Markdown
     */
    public static String normalizeShell(TemplateVersion template, String markdown) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(markdown, "markdown");

        MarkdownDocument document = MarkdownDocument.parse(markdown);
        Map<String, ParsedSection> matched = matchSections(template, document);

        StringBuilder builder = new StringBuilder();
        document.documentTitle().ifPresent(title -> builder.append("# ").append(title.text()).append('\n'));
        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            ParsedSection section = matched.get(rule.sectionKey());
            if (section == null) {
                continue;
            }
            TemplateRenderer.appendSection(builder, rule.title(), rule.sectionKey(), section.body());
        }
        for (ParsedSection section : unmatchedTopLevelSections(document, matched)) {
            TemplateRenderer.appendSection(builder, section.title(), null, section.body());
        }
        return Texts.finishDocument(builder);
    }

    private static Map<String, ParsedSection> matchSections(TemplateVersion template, MarkdownDocument document) {
        Map<String, ParsedSection> matched = new LinkedHashMap<>();
        List<ParsedSection> remaining = new ArrayList<>(document.sections());

        // 第一轮：按锚点匹配
        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            document.sectionByKey(rule.sectionKey()).ifPresent(section -> {
                matched.put(rule.sectionKey(), section);
                remaining.remove(section);
            });
        }
        // 第二轮：按规范化标题匹配尚未匹配的章节
        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            if (matched.containsKey(rule.sectionKey())) {
                continue;
            }
            String expectedTitle = Texts.normalizeTitle(rule.title());
            remaining.stream()
                    .filter(section -> section.level() == 2)
                    .filter(section -> Texts.normalizeTitle(section.title()).equals(expectedTitle))
                    .findFirst()
                    .ifPresent(section -> {
                        matched.put(rule.sectionKey(), section);
                        remaining.remove(section);
                    });
        }
        return matched;
    }

    private static List<ParsedSection> unmatchedTopLevelSections(
            MarkdownDocument document, Map<String, ParsedSection> matched) {
        List<ParsedSection> unmatched = new ArrayList<>();
        for (ParsedSection section : document.topLevelSections()) {
            if (!matched.containsValue(section)) {
                unmatched.add(section);
            }
        }
        return unmatched;
    }
}