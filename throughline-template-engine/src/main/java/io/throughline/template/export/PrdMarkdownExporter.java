package io.throughline.template.export;

import java.util.Objects;

/**
 * 干净的 PRD Markdown 导出器（技术方案 §7.8、§15）。
 *
 * <p>只渲染当前通过验收的 PRD 正文：按允许列表清洗原始 HTML、HTML 注释与不安全链接，
 * 并在文档标题之后写入可追溯的版本信息（PRD 版本、需求基线版本、模板版本、导出时间、内容哈希）。
 * 内部讨论、Agent 私有推理、专家意见与评审过程不在此输入中，因此不会出现在导出文件里。
 */
public final class PrdMarkdownExporter {

    private PrdMarkdownExporter() {
    }

    /**
     * 渲染导出文件。
     *
     * @param prdMarkdown 通过验收的 PRD Markdown 正文
     * @param metadata    可追溯版本信息
     * @return 清洗并带版本头信息的 Markdown
     */
    public static String export(String prdMarkdown, ExportMetadata metadata) {
        Objects.requireNonNull(prdMarkdown, "prdMarkdown");
        Objects.requireNonNull(metadata, "metadata");
        String sanitized = MarkdownSanitizer.sanitize(prdMarkdown);
        String info = infoBlock(metadata);
        int titleEnd = firstTitleLineEnd(sanitized);
        if (titleEnd < 0) {
            return info + "\n\n" + sanitized;
        }
        String head = sanitized.substring(0, titleEnd);
        String tail = sanitized.substring(titleEnd);
        return head + "\n\n" + info + tail;
    }

    private static String infoBlock(ExportMetadata metadata) {
        return "> **导出信息**\n"
                + ">\n"
                + "> - PRD 版本：" + MarkdownSanitizer.plainText(metadata.prdVersion().toString()) + "\n"
                + "> - 需求基线版本：" + MarkdownSanitizer.plainText(metadata.requirementBaselineVersion()) + "\n"
                + "> - 模板版本：" + MarkdownSanitizer.plainText(metadata.templateVersion()) + "\n"
                + "> - 导出时间：" + metadata.exportedAt().toString() + "\n"
                + "> - 内容 SHA-256：" + MarkdownSanitizer.plainText(metadata.contentSha256());
    }

    /** 返回第一个一级标题行的结束位置（不含换行）；没有一级标题时返回 -1。 */
    private static int firstTitleLineEnd(String markdown) {
        int lineStart = 0;
        while (lineStart <= markdown.length()) {
            int lineEnd = markdown.indexOf('\n', lineStart);
            if (lineEnd < 0) {
                lineEnd = markdown.length();
            }
            String line = markdown.substring(lineStart, lineEnd);
            if (line.startsWith("# ") && !line.substring(2).isBlank()) {
                return lineEnd;
            }
            if (lineEnd == markdown.length()) {
                break;
            }
            lineStart = lineEnd + 1;
        }
        return -1;
    }
}
