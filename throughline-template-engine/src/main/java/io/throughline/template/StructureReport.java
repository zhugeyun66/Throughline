package io.throughline.template;

import java.util.List;

/**
 * 结构检查报告。没有任何 ERROR 时结构检查通过（技术方案 §7.5）。
 *
 * <p>结构检查不判断内容是否优秀，不能用“章节齐全”替代质量验收。
 */
public record StructureReport(List<StructureIssue> issues) {

    public StructureReport {
        issues = List.copyOf(issues);
    }

    public boolean passed() {
        return errors().isEmpty();
    }

    public List<StructureIssue> errors() {
        return issues.stream().filter(issue -> issue.severity() == IssueSeverity.ERROR).toList();
    }

    public List<StructureIssue> warnings() {
        return issues.stream().filter(issue -> issue.severity() == IssueSeverity.WARNING).toList();
    }

    public boolean hasCode(String code) {
        return issues.stream().anyMatch(issue -> issue.code().equals(code));
    }
}