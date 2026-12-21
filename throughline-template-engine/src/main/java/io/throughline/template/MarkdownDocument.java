package io.throughline.template;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 解析后的 Markdown 文档。
 *
 * <p>解析器只识别结构（ATX 标题、代码围栏、章节边界），文档内容一律当作数据处理，
 * 不执行其中的任何指令（技术方案 §15）。只支持 ATX 标题；Setext 标题不在支持范围内。
 */
public record MarkdownDocument(
        String text,
        List<String> lines,
        List<MarkdownHeading> headings,
        List<ParsedSection> sections,
        List<TextLine> visibleLines,
        boolean fencesBalanced,
        Integer unclosedFenceLine) {

    private static final Pattern FENCE = Pattern.compile("^(`{3,}|~{3,})(.*)$");
    private static final Pattern ATX = Pattern.compile("^ {0,3}(#{1,6})\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern ANCHOR = Pattern.compile("\\s*\\{#([A-Za-z0-9_-]+)}\\s*$");

    public static MarkdownDocument parse(String markdown) {
        Objects.requireNonNull(markdown, "markdown");
        String normalized = Texts.normalizeLineEndings(markdown);
        List<String> lines = List.of(normalized.split("\n", -1));

        List<MarkdownHeading> headings = new ArrayList<>();
        List<TextLine> visibleLines = new ArrayList<>();
        boolean inFence = false;
        char fenceChar = 0;
        int fenceLength = 0;
        int fenceStartLine = 0;

        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index);
            int number = index + 1;
            String stripped = line.stripLeading();
            int indent = line.length() - stripped.length();

            Matcher fence = FENCE.matcher(stripped);
            if (indent <= 3 && fence.matches()) {
                char marker = fence.group(1).charAt(0);
                int length = fence.group(1).length();
                if (!inFence) {
                    inFence = true;
                    fenceChar = marker;
                    fenceLength = length;
                    fenceStartLine = number;
                    continue;
                }
                if (marker == fenceChar && length >= fenceLength && fence.group(2).isBlank()) {
                    inFence = false;
                    continue;
                }
                continue;
            }
            if (inFence) {
                continue;
            }

            visibleLines.add(new TextLine(number, line));

            Matcher heading = ATX.matcher(line);
            if (heading.matches()) {
                headings.add(parseHeading(heading, number));
            }
        }

        Integer unclosed = inFence ? fenceStartLine : null;
        return new MarkdownDocument(
                normalized,
                lines,
                List.copyOf(headings),
                buildSections(lines, headings),
                List.copyOf(visibleLines),
                unclosed == null,
                unclosed);
    }

    /** 顶层章节：二级标题对应的章节；三级及以下标题属于章节内的条目。 */
    public List<ParsedSection> topLevelSections() {
        return sections.stream().filter(section -> section.level() == 2).toList();
    }
    public Optional<ParsedSection> sectionByKey(String key) {
        return sections.stream().filter(section -> key.equals(section.key())).findFirst();
    }

    public List<ParsedSection> sectionsByKey(String key) {
        return sections.stream().filter(section -> key.equals(section.key())).toList();
    }

    public List<MarkdownHeading> level1Headings() {
        return headings.stream().filter(heading -> heading.level() == 1).toList();
    }

    /** 文档标题：第一个一级标题。 */
    public Optional<MarkdownHeading> documentTitle() {
        return level1Headings().stream().findFirst();
    }

    private static MarkdownHeading parseHeading(Matcher matcher, int line) {
        int level = matcher.group(1).length();
        String raw = matcher.group(2).trim();
        String anchor = null;
        Matcher anchorMatcher = ANCHOR.matcher(raw);
        if (anchorMatcher.find()) {
            anchor = anchorMatcher.group(1);
            raw = raw.substring(0, anchorMatcher.start()).trim();
        }
        raw = raw.replaceFirst("\\s*#+\\s*$", "").trim();
        return new MarkdownHeading(level, raw, anchor, line);
    }

    private static List<ParsedSection> buildSections(List<String> lines, List<MarkdownHeading> headings) {
        List<ParsedSection> sections = new ArrayList<>();
        for (int index = 0; index < headings.size(); index++) {
            MarkdownHeading heading = headings.get(index);
            if (heading.level() < 2) {
                continue;
            }
            int boundary = headings.size();
            for (int next = index + 1; next < headings.size(); next++) {
                if (headings.get(next).level() <= heading.level()) {
                    boundary = next;
                    break;
                }
            }
            int endLine = boundary < headings.size() ? headings.get(boundary).line() : lines.size() + 1;
            List<MarkdownHeading> subHeadings = new ArrayList<>();
            for (int next = index + 1; next < boundary; next++) {
                subHeadings.add(headings.get(next));
            }
            String body = String.join("\n", lines.subList(heading.line(), Math.min(endLine - 1, lines.size())));
            sections.add(new ParsedSection(
                    heading.anchor(), heading.text(), heading.level(), heading.line(), endLine, body, subHeadings));
        }
        return List.copyOf(sections);
    }
}