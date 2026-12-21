package io.throughline.template;

import java.util.Objects;

/**
 * 一条结构检查结果。
 *
 * @param code       问题编码
 * @param severity   严重程度
 * @param message    可读说明
 * @param line       文档行号，可为空
 * @param sectionKey 关联章节键，可为空
 */
public record StructureIssue(String code, IssueSeverity severity, String message, Integer line, String sectionKey) {

    public StructureIssue {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
    }

    public static StructureIssue error(String code, String message, Integer line, String sectionKey) {
        return new StructureIssue(code, IssueSeverity.ERROR, message, line, sectionKey);
    }

    public static StructureIssue warning(String code, String message, Integer line, String sectionKey) {
        return new StructureIssue(code, IssueSeverity.WARNING, message, line, sectionKey);
    }
}