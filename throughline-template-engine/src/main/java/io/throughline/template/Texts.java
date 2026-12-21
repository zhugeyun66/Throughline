package io.throughline.template;

import java.util.ArrayList;
import java.util.List;

/**
 * 模板引擎内部文本工具。
 */
final class Texts {

    private Texts() {
    }

    static String requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + " 不能为空");
        }
        return value;
    }

    /** 统一换行符为 LF。 */
    static String normalizeLineEndings(String text) {
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    /** 去掉首尾空行，保留内部空行与内容。 */
    static String trimBlankEdges(String text) {
        List<String> lines = new ArrayList<>(List.of(normalizeLineEndings(text).split("\n", -1)));
        while (!lines.isEmpty() && lines.get(0).isBlank()) {
            lines.remove(0);
        }
        while (!lines.isEmpty() && lines.get(lines.size() - 1).isBlank()) {
            lines.remove(lines.size() - 1);
        }
        return String.join("\n", lines);
    }

    /**
     * 规范化标题文本：去掉锚点、前导编号和首尾标点，用于按标题匹配模板章节。
     */
    static String normalizeTitle(String title) {
        String value = title == null ? "" : title.trim();
        value = value.replaceAll("\\s*\\{#[A-Za-z0-9_-]+}\\s*$", "");
        value = value.replaceAll("^\\d+([.．、]\\d+)*[.．、:：\\s]+", "");
        value = value.replaceAll("[:：\\s]+$", "");
        return value.replaceAll("\\s+", " ").toLowerCase();
    }
    /** 文档收尾：去掉首尾空行，并以单个换行结束；空文档返回空串。 */
    static String finishDocument(StringBuilder builder) {
        String trimmed = trimBlankEdges(builder.toString());
        return trimmed.isEmpty() ? "" : trimmed + "\n";
    }
}
