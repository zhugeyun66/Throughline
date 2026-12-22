package io.throughline.springai.knowledge;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * 确定性知识切片：按字符长度切分，尽量在换行处断开，保存原文起止位置（技术方案 §10.2）。
 *
 * <p>相同正文与参数总是得到相同切片；相邻切片可重叠以便跨段语义连续。
 */
public final class KnowledgeChunker {

    private KnowledgeChunker() {
    }

    /**
     * 一个原文切片。
     *
     * @param charStart 起始字符下标（含）
     * @param charEnd   结束字符下标（不含）
     * @param text      切片文本，恒等于 {@code content.substring(charStart, charEnd)}
     */
    public record TextSlice(int charStart, int charEnd, String text) {
        public TextSlice {
            if (charStart < 0 || charEnd <= charStart) {
                throw new IllegalArgumentException("切片范围非法：" + charStart + "-" + charEnd);
            }
            Objects.requireNonNull(text, "text");
        }
    }

    public static List<TextSlice> chunk(String content, int chunkSize, int chunkOverlap) {
        Objects.requireNonNull(content, "content");
        if (chunkSize < 1) {
            throw new IllegalArgumentException("chunkSize 必须为正数");
        }
        if (chunkOverlap < 0 || chunkOverlap >= chunkSize) {
            throw new IllegalArgumentException("chunkOverlap 必须小于 chunkSize 且非负");
        }
        List<TextSlice> slices = new ArrayList<>();
        int length = content.length();
        int cursor = skipWhitespace(content, 0);
        while (cursor < length) {
            int maxEnd = Math.min(length, cursor + chunkSize);
            int end = maxEnd;
            if (maxEnd < length) {
                int minBreak = cursor + Math.max(1, chunkSize / 2);
                int newline = content.lastIndexOf('\n', maxEnd - 1);
                if (newline >= minBreak) {
                    end = newline;
                }
            }
            int trimmedEnd = end;
            while (trimmedEnd > cursor && Character.isWhitespace(content.charAt(trimmedEnd - 1))) {
                trimmedEnd--;
            }
            if (trimmedEnd > cursor) {
                slices.add(new TextSlice(cursor, trimmedEnd, content.substring(cursor, trimmedEnd)));
            }
            if (end >= length) {
                break;
            }
            int next = Math.max(cursor + 1, end - chunkOverlap);
            cursor = Math.max(skipWhitespace(content, next), cursor + 1);
        }
        return List.copyOf(slices);
    }

    private static int skipWhitespace(String content, int from) {
        int index = Math.max(0, from);
        while (index < content.length() && Character.isWhitespace(content.charAt(index))) {
            index++;
        }
        return index;
    }
}
