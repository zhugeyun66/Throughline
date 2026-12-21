package io.throughline.artifact;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 标准 PRD 模板包的一个版本（技术方案 §8.1）。
 *
 * <p>模板不是提示词，而是版本化资产：Markdown 骨架、结构规则、写作规范、完整示例、校验规则和版本变更说明。
 * 版本不可变；升级只新增版本，不修改旧版本。项目启动时固定 {@code templateId + version + sha256}。
 */
public record TemplateVersion(
        String templateId,
        String version,
        String skeleton,
        List<SectionRule> sectionRules,
        String writingGuide,
        String examplePrd,
        List<String> validationRules,
        String changeNote,
        String supersedesVersion,
        ContentHash sha256,
        Instant publishedAt) {

    public enum SectionRequirement {
        /** 必填章节，始终出现。 */
        REQUIRED,
        /** 条件章节：不适用时保留标题并写明“不适用”和原因。 */
        CONDITIONAL,
        /** 可选扩展章节。 */
        OPTIONAL
    }

    /**
     * 章节结构规则。
     *
     * @param sectionKey     章节键
     * @param title          章节标题
     * @param requirement    必填 / 条件 / 可选
     * @param order          章节顺序
     * @param condition      条件章节的适用条件
     * @param requiredFields 该章节条目必须具备的字段
     */
    public record SectionRule(
            String sectionKey,
            String title,
            SectionRequirement requirement,
            int order,
            String condition,
            List<String> requiredFields) {

        public SectionRule {
            Texts.requireText(sectionKey, "sectionKey");
            Texts.requireText(title, "title");
            Objects.requireNonNull(requirement, "requirement");
            if (order < 0) {
                throw new IllegalArgumentException("章节顺序不能为负数");
            }
            if (requirement == SectionRequirement.CONDITIONAL && (condition == null || condition.isBlank())) {
                throw new IllegalArgumentException("条件章节必须说明适用条件");
            }
            requiredFields = requiredFields == null ? List.of() : List.copyOf(requiredFields);
        }
    }

    public TemplateVersion {
        Texts.requireText(templateId, "templateId");
        Texts.requireText(version, "version");
        Objects.requireNonNull(skeleton, "skeleton");
        sectionRules = List.copyOf(Objects.requireNonNull(sectionRules, "sectionRules"));
        if (sectionRules.isEmpty()) {
            throw new IllegalArgumentException("模板至少要有一个章节规则");
        }
        if (sectionRules.stream().map(SectionRule::sectionKey).distinct().count() != sectionRules.size()) {
            throw new IllegalArgumentException("章节键重复");
        }
        if (sectionRules.stream().map(SectionRule::order).distinct().count() != sectionRules.size()) {
            throw new IllegalArgumentException("章节顺序重复");
        }
        if (sectionRules.stream().noneMatch(rule -> rule.requirement() == SectionRequirement.REQUIRED)) {
            throw new IllegalArgumentException("模板至少要有一个必填章节");
        }
        Objects.requireNonNull(writingGuide, "writingGuide");
        Objects.requireNonNull(examplePrd, "examplePrd");
        validationRules = validationRules == null ? List.of() : List.copyOf(validationRules);
        Objects.requireNonNull(sha256, "sha256");
        if (!ContentHash.of(canonicalContent(
                        templateId, version, skeleton, sectionRules, writingGuide, examplePrd, validationRules,
                        changeNote, supersedesVersion))
                .equals(sha256)) {
            throw new IllegalArgumentException("sha256 与模板包内容不一致");
        }
        Objects.requireNonNull(publishedAt, "publishedAt");
    }

    public static TemplateVersion publish(
            String templateId,
            String version,
            String skeleton,
            List<SectionRule> sectionRules,
            String writingGuide,
            String examplePrd,
            List<String> validationRules,
            String changeNote,
            String supersedesVersion,
            Instant now) {
        ContentHash hash = ContentHash.of(canonicalContent(
                templateId, version, skeleton, sectionRules, writingGuide, examplePrd, validationRules,
                changeNote, supersedesVersion));
        return new TemplateVersion(
                templateId, version, skeleton, sectionRules, writingGuide, examplePrd, validationRules,
                changeNote, supersedesVersion, hash, now);
    }

    public List<SectionRule> orderedSections() {
        return sectionRules.stream()
                .sorted(Comparator.comparingInt(SectionRule::order))
                .collect(Collectors.toList());
    }

    public List<SectionRule> requiredSections() {
        return sectionRules.stream()
                .filter(rule -> rule.requirement() == SectionRequirement.REQUIRED)
                .collect(Collectors.toList());
    }

    public Optional<SectionRule> sectionRule(String sectionKey) {
        return sectionRules.stream().filter(rule -> rule.sectionKey().equals(sectionKey)).findFirst();
    }

    public Set<String> sectionKeys() {
        return sectionRules.stream().map(SectionRule::sectionKey).collect(Collectors.toSet());
    }

    private static String canonicalContent(
            String templateId,
            String version,
            String skeleton,
            List<SectionRule> sectionRules,
            String writingGuide,
            String examplePrd,
            List<String> validationRules,
            String changeNote,
            String supersedesVersion) {
        StringBuilder builder = new StringBuilder()
                .append(templateId).append('\n')
                .append(version).append('\n')
                .append(skeleton).append('\n')
                .append(writingGuide).append('\n')
                .append(examplePrd).append('\n')
                .append(changeNote == null ? "" : changeNote).append('\n')
                .append(supersedesVersion == null ? "" : supersedesVersion).append('\n');
        sectionRules.stream()
                .sorted(Comparator.comparingInt(SectionRule::order))
                .forEach(rule -> builder
                        .append(rule.sectionKey()).append('|')
                        .append(rule.title()).append('|')
                        .append(rule.requirement()).append('|')
                        .append(rule.order()).append('|')
                        .append(rule.condition() == null ? "" : rule.condition()).append('|')
                        .append(String.join(",", rule.requiredFields()))
                        .append('\n'));
        validationRules.forEach(rule -> builder.append(rule).append('\n'));
        return builder.toString();
    }
}