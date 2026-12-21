package io.throughline.template;

import java.util.List;

/**
 * 解析出的章节：从标题行到下一个同级或上级标题之间的内容。
 *
 * @param key         章节键（来自标题锚点），可为空
 * @param title       标题文本
 * @param level       标题级别
 * @param headingLine 标题行号
 * @param endLine     章节结束行号（不含，1 开始；文档末尾为总行数 + 1）
 * @param body        章节正文（不含标题行）
 * @param subHeadings 章节内的下级标题
 */
public record ParsedSection(
        String key,
        String title,
        int level,
        int headingLine,
        int endLine,
        String body,
        List<MarkdownHeading> subHeadings) {

    public ParsedSection {
        subHeadings = List.copyOf(subHeadings);
    }

    public boolean isBlank() {
        return body.isBlank();
    }
}