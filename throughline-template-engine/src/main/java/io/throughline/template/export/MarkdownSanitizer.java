package io.throughline.template.export;

import java.util.Locale;
import java.util.Objects;

/**
 * 导出渲染的允许列表清洗（技术方案 §7.8、§15，PRD Markdown 约定 §3）。
 *
 * <p>只保留允许的 Markdown 结构：标题、列表、引用、表格、代码围栏、安全的行内格式，
 * 以及仅限 {@code http/https/mailto} 或相对路径的链接。其余原始 HTML 标签、HTML 注释与
 * 不安全链接（{@code javascript:}、{@code vbscript:}、{@code data:} 等）在导出时被忽略。
 * 代码围栏内的内容原样保留，不参与清洗。
 */
public final class MarkdownSanitizer {

    private static final String PLAIN_ESCAPED = "\\`*_[]#|~";

    private MarkdownSanitizer() {
    }

    /** 按允许列表清洗整篇 Markdown，保持其余内容与行序不变。 */
    public static String sanitize(String markdown) {
        Objects.requireNonNull(markdown, "markdown");
        String normalized = markdown.replace("\r\n", "\n").replace('\r', '\n');
        return sanitizeLines(normalized);
    }

    /**
     * 清洗行内字段（评审摘要、版本说明等），输出可直接嵌入 Markdown 的纯文本：
     * 去掉 HTML 注释/标签，转义 Markdown 控制字符，折叠换行。
     */
    public static String plainText(String value) {
        if (value == null) {
            return "";
        }
        String collapsed = value.replace('\r', ' ').replace('\n', ' ').replace('\t', ' ');
        String withoutComments = removeAllComments(collapsed);
        String withoutTags = stripTags(withoutComments);
        StringBuilder out = new StringBuilder(withoutTags.length() + 8);
        boolean lastSpace = false;
        for (int i = 0; i < withoutTags.length(); i++) {
            char ch = withoutTags.charAt(i);
            if (ch < 0x20 || ch == 0x7f) {
                continue;
            }
            if (ch == ' ') {
                if (!lastSpace && out.length() > 0) {
                    out.append(' ');
                }
                lastSpace = true;
                continue;
            }
            lastSpace = false;
            if (PLAIN_ESCAPED.indexOf(ch) >= 0) {
                out.append('\\');
            }
            out.append(ch);
        }
        return out.toString().trim();
    }

    private static String sanitizeLines(String normalized) {
        String[] lines = normalized.split("\n", -1);
        StringBuilder out = new StringBuilder(normalized.length() + 16);
        String openFence = null;
        boolean inComment = false;
        for (int index = 0; index < lines.length; index++) {
            String line = lines[index];
            String result;
            if (openFence != null) {
                result = line;
                if (closesFence(line, openFence)) {
                    openFence = null;
                }
            } else {
                String fence = fenceMarker(line);
                if (fence != null && !inComment) {
                    openFence = fence;
                    result = line;
                } else {
                    CommentStrip strip = stripHtmlComments(line, inComment);
                    inComment = strip.inComment();
                    result = sanitizeLine(strip.text());
                }
            }
            if (index > 0) {
                out.append('\n');
            }
            out.append(result);
        }
        return out.toString();
    }

    private static String sanitizeLine(String line) {
        if (isReferenceDefinition(line) && !hasSafeReferenceDestination(line)) {
            return "";
        }
        return sanitizeLinks(stripTags(line));
    }

    // ---- code fences ----

    private static String fenceMarker(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        if (i >= line.length()) {
            return null;
        }
        char marker = line.charAt(i);
        if (marker != '`' && marker != '~') {
            return null;
        }
        int j = i;
        while (j < line.length() && line.charAt(j) == marker) {
            j++;
        }
        int length = j - i;
        if (length < 3) {
            return null;
        }
        if (marker == '`' && line.indexOf('`', j) >= 0) {
            return null;
        }
        return String.valueOf(marker).repeat(length);
    }

    private static boolean closesFence(String line, String marker) {
        char markerChar = marker.charAt(0);
        int needed = marker.length();
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        int j = i;
        while (j < line.length() && line.charAt(j) == markerChar) {
            j++;
        }
        if (j - i < needed) {
            return false;
        }
        return line.substring(j).isBlank();
    }

    // ---- HTML comments & tags ----

    private record CommentStrip(String text, boolean inComment) {
    }

    private static CommentStrip stripHtmlComments(String line, boolean inComment) {
        StringBuilder out = new StringBuilder(line.length());
        boolean in = inComment;
        int i = 0;
        while (i < line.length()) {
            if (in) {
                int end = line.indexOf("-->", i);
                if (end < 0) {
                    return new CommentStrip(out.toString(), true);
                }
                i = end + 3;
                in = false;
            } else {
                int start = line.indexOf("<!--", i);
                if (start < 0) {
                    out.append(line, i, line.length());
                    break;
                }
                out.append(line, i, start);
                i = start + 4;
                in = true;
            }
        }
        return new CommentStrip(out.toString(), in);
    }

    private static String removeAllComments(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            int start = text.indexOf("<!--", i);
            if (start < 0) {
                out.append(text, i, text.length());
                break;
            }
            out.append(text, i, start);
            int end = text.indexOf("-->", start + 4);
            if (end < 0) {
                break;
            }
            i = end + 3;
        }
        return out.toString();
    }

    private static String stripTags(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        while (i < text.length()) {
            char ch = text.charAt(i);
            if (ch != '<') {
                out.append(ch);
                i++;
                continue;
            }
            int end = text.indexOf('>', i + 1);
            if (end < 0) {
                out.append("&lt;");
                i++;
                continue;
            }
            String inner = text.substring(i + 1, end);
            if (isSafeAutolink(inner)) {
                out.append('<').append(inner).append('>');
                i = end + 1;
                continue;
            }
            if (looksLikeTag(inner)) {
                i = end + 1;
                continue;
            }
            out.append("&lt;");
            i++;
        }
        return out.toString();
    }

    private static boolean looksLikeTag(String inner) {
        if (inner.isEmpty()) {
            return true;
        }
        char first = inner.charAt(0);
        if (first == '!' || first == '?' || first == '/') {
            return true;
        }
        return Character.isLetter(first);
    }

    private static boolean isSafeAutolink(String inner) {
        if (inner.isEmpty() || containsControl(inner)) {
            return false;
        }
        String lower = inner.toLowerCase(Locale.ROOT);
        if (lower.startsWith("http://") || lower.startsWith("https://") || lower.startsWith("mailto:")) {
            return !inner.chars().anyMatch(ch -> Character.isWhitespace(ch));
        }
        return inner.matches("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}");
    }

    // ---- links ----

    private static boolean isReferenceDefinition(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        if (i >= line.length() || line.charAt(i) != '[') {
            return false;
        }
        int close = findClosing(line, i, '[', ']');
        return close > i && close + 1 < line.length() && line.charAt(close + 1) == ':';
    }

    private static boolean hasSafeReferenceDestination(String line) {
        int i = 0;
        while (i < line.length() && i < 3 && line.charAt(i) == ' ') {
            i++;
        }
        int close = findClosing(line, i, '[', ']');
        String rest = line.substring(close + 2).trim();
        return isSafeUrl(extractDestination(rest));
    }

    private static String sanitizeLinks(String line) {
        StringBuilder out = new StringBuilder(line.length());
        int i = 0;
        int length = line.length();
        while (i < length) {
            char ch = line.charAt(i);
            if (ch == '\\' && i + 1 < length) {
                out.append(ch).append(line.charAt(i + 1));
                i += 2;
                continue;
            }
            boolean image = ch == '!' && i + 1 < length && line.charAt(i + 1) == '[';
            int bracket = image ? i + 1 : i;
            if (ch == '[' || image) {
                int labelEnd = findClosing(line, bracket, '[', ']');
                if (labelEnd > 0 && labelEnd + 1 < length && line.charAt(labelEnd + 1) == '(') {
                    int destEnd = findClosing(line, labelEnd + 1, '(', ')');
                    if (destEnd > 0) {
                        String label = line.substring(bracket + 1, labelEnd);
                        String destination = extractDestination(line.substring(labelEnd + 2, destEnd));
                        if (isSafeUrl(destination)) {
                            out.append(image ? "!" : "").append('[')
                                    .append(sanitizeLinks(label)).append(']')
                                    .append(line, labelEnd + 1, destEnd + 1);
                        } else {
                            out.append(sanitizeLinks(label.isEmpty() && image ? "图片" : label));
                        }
                        i = destEnd + 1;
                        continue;
                    }
                }
            }
            out.append(ch);
            i++;
        }
        return out.toString();
    }

    /** 查找与起始开括号配对的闭括号；找不到返回 -1。支持反斜杠转义与嵌套。 */
    private static int findClosing(String text, int openIndex, char open, char close) {
        int depth = 0;
        for (int i = openIndex; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (ch == '\\' && i + 1 < text.length()) {
                i++;
                continue;
            }
            if (ch == open) {
                depth++;
            } else if (ch == close) {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static String extractDestination(String rawDestination) {
        String trimmed = rawDestination.trim();
        if (trimmed.isEmpty()) {
            return "";
        }
        if (trimmed.charAt(0) == '<') {
            int end = trimmed.indexOf('>');
            if (end > 0) {
                return trimmed.substring(1, end).trim();
            }
            return "";
        }
        int space = -1;
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                space = i;
                break;
            }
        }
        return space < 0 ? trimmed : trimmed.substring(0, space);
    }

    /** 链接允许列表：http / https / mailto 或相对路径；拒绝控制字符与所有其他协议。 */
    static boolean isSafeUrl(String rawUrl) {
        if (rawUrl == null) {
            return false;
        }
        String url = rawUrl.trim();
        if (url.isEmpty() || containsControl(url)) {
            return false;
        }
        if (url.chars().anyMatch(Character::isWhitespace)) {
            return false;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        if (lower.startsWith("//")) {
            return false;
        }
        int colon = lower.indexOf(':');
        if (colon < 0) {
            return true;
        }
        int slash = lower.indexOf('/');
        int query = lower.indexOf('?');
        int fragment = lower.indexOf('#');
        int firstDelimiter = minPositive(slash, query, fragment);
        if (firstDelimiter >= 0 && colon > firstDelimiter) {
            // 冒号出现在路径/查询之后，例如 /a:b 或 #x:y，属于相对路径。
            return true;
        }
        String scheme = lower.substring(0, colon);
        return scheme.equals("http") || scheme.equals("https") || scheme.equals("mailto");
    }

    private static int minPositive(int... values) {
        int min = -1;
        for (int value : values) {
            if (value >= 0 && (min < 0 || value < min)) {
                min = value;
            }
        }
        return min;
    }

    private static boolean containsControl(String value) {
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (ch < 0x20 || ch == 0x7f) {
                return true;
            }
        }
        return false;
    }
}
