package io.throughline.template;

/**
 * Markdown 标题。
 *
 * @param level  标题级别（1-6）
 * @param text   标题文本（不含锚点与结尾的 #）
 * @param anchor 标题末尾 {@code {#section_key}} 形式的章节键，可为空
 * @param line   行号（从 1 开始）
 */
public record MarkdownHeading(int level, String text, String anchor, int line) {
}