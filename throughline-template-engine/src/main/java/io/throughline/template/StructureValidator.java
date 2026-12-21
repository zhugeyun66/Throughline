package io.throughline.template;

import io.throughline.artifact.TemplateVersion;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 模板结构校验器（技术方案 §7.5）：确定性程序检查，不调用任何模型。
 *
 * <p>检查项：
 * <ul>
 *   <li>模板版本与哈希：校验所用模板必须等于工作流快照版本；文档信息中的模板版本与哈希声明必须一致。</li>
 *   <li>必备章节与条件章节是否齐全、顺序是否正确。</li>
 *   <li>条件章节是否填写，或明确标记“不适用”并给出原因。</li>
 *   <li>功能条目是否具备模板要求的字段。</li>
 *   <li>条目编号是否重复，{@code [[编号]]} 引用是否有效。</li>
 *   <li>Markdown 是否可解析，是否存在异常嵌入内容或损坏结构。</li>
 * </ul>
 *
 * <p>校验器按工作流快照的模板版本取模板，不能按项目当前版本，否则模板升级会悄悄改变在途流程的校验标准。
 * 文档内容一律当作数据处理，不执行其中的任何指令。
 */
public final class StructureValidator {

    private static final Pattern REFERENCE = Pattern.compile("\\[\\[([^\\]\\s]+)]]");
    private static final Pattern DANGEROUS_CONTENT = Pattern.compile(
            "(?i)<\\s*(script|iframe|object|embed|form|style|link|meta)\\b"
                    + "|javascript\\s*:|vbscript\\s*:|data\\s*:\\s*text/html"
                    + "|\\son(click|load|error|mouseover|focus|submit)\\s*=");
    private static final Pattern RAW_HTML = Pattern.compile("</?[A-Za-z][A-Za-z0-9-]*(\\s[^<>]*)?/?>");
    private static final Pattern HTML_COMMENT = Pattern.compile("<!--");
    private static final Pattern BULLET_FIELD =
            Pattern.compile("^\\s*[-*+]\\s*\\**\\s*([^：:*\\s][^：:*]{0,19})\\s*\\**\\s*[：:]\\s*(.*)$");
    private static final Pattern TEMPLATE_VERSION = Pattern.compile(
            "(?im)^\\s*[-*+]?\\s*\\**\\s*(?:模板版本|templateVersion)\\s*\\**\\s*[：:]\\s*\\**\\s*(\\S+?)\\s*\\**\\s*$");
    private static final Pattern TEMPLATE_HASH = Pattern.compile(
            "(?im)^\\s*[-*+]?\\s*\\**\\s*(?:模板哈希|模板\\s*sha256|templateSha256)\\s*\\**\\s*[：:]\\s*\\**\\s*(\\S+?)\\s*\\**\\s*$");
    private static final Pattern NOT_APPLICABLE_START =
            Pattern.compile("^(不适用|N/?A|not applicable)", Pattern.CASE_INSENSITIVE);
    private static final Pattern REASON_LINE =
            Pattern.compile("(?im)^\\s*[-*+]?\\s*\\**\\s*(?:原因|理由|reason)\\s*\\**\\s*[：:]\\s*\\S+");

    private static final int SECTION_LEVEL = 2;
    private static final int ENTRY_LEVEL = 3;

    /** 使用模板自身版本作为快照版本，且不校验需求引用。 */
    public StructureReport validate(TemplateVersion template, String markdown) {
        return validate(template, template.version(), markdown, Set.of());
    }

    /**
     * 执行结构检查。
     *
     * @param template                指定版本的模板包
     * @param expectedTemplateVersion 工作流快照的模板版本
     * @param markdown                待校验的 Markdown（导入模式应先做外壳规范化）
     * @param knownRequirementIds     冻结需求基线中的条目编号，用于校验 {@code [[编号]]} 引用
     */
    public StructureReport validate(
            TemplateVersion template,
            String expectedTemplateVersion,
            String markdown,
            Set<String> knownRequirementIds) {
        Objects.requireNonNull(template, "template");
        Objects.requireNonNull(expectedTemplateVersion, "expectedTemplateVersion");
        Objects.requireNonNull(markdown, "markdown");
        Set<String> requirementIds = knownRequirementIds == null ? Set.of() : Set.copyOf(knownRequirementIds);

        List<StructureIssue> issues = new ArrayList<>();
        if (!template.version().equals(expectedTemplateVersion)) {
            issues.add(StructureIssue.error(
                    "TEMPLATE_SNAPSHOT_MISMATCH",
                    "校验使用的模板版本 " + template.version() + " 与工作流快照版本 " + expectedTemplateVersion + " 不一致",
                    null,
                    null));
        }

        MarkdownDocument document = MarkdownDocument.parse(markdown);
        if (document.text().isBlank()) {
            issues.add(StructureIssue.error("EMPTY_DOCUMENT", "文档为空", null, null));
            return new StructureReport(issues);
        }

        checkFences(document, issues);
        checkDocumentTitle(document, issues);
        checkSections(template, document, issues);
        Set<String> definedEntryIds = checkBodies(template, document, issues);
        checkReferences(document, definedEntryIds, requirementIds, issues);
        checkEmbeddedContent(document, issues);
        checkHeadingLevels(document, issues);
        checkTemplateDeclaration(template, document, issues);
        return new StructureReport(issues);
    }

    private void checkFences(MarkdownDocument document, List<StructureIssue> issues) {
        if (!document.fencesBalanced()) {
            issues.add(StructureIssue.error(
                    "UNBALANCED_CODE_FENCE",
                    "代码围栏未闭合，Markdown 结构损坏",
                    document.unclosedFenceLine(),
                    null));
        }
    }

    private void checkDocumentTitle(MarkdownDocument document, List<StructureIssue> issues) {
        List<MarkdownHeading> titles = document.level1Headings();
        if (titles.isEmpty()) {
            issues.add(StructureIssue.error("MISSING_DOCUMENT_TITLE", "缺少一级标题作为文档标题", null, null));
            return;
        }
        if (titles.size() > 1) {
            issues.add(StructureIssue.error(
                    "MULTIPLE_DOCUMENT_TITLES", "文档只能有一个一级标题", titles.get(1).line(), null));
        }
        if (!document.headings().get(0).equals(titles.get(0))) {
            issues.add(StructureIssue.error(
                    "DOCUMENT_TITLE_NOT_FIRST", "文档标题必须是第一个标题", titles.get(0).line(), null));
        }
    }

    private void checkSections(TemplateVersion template, MarkdownDocument document, List<StructureIssue> issues) {
        Set<String> templateKeys = template.sectionKeys();
        List<String> documentOrder = new ArrayList<>();

        for (ParsedSection section : document.sections()) {
            if (section.key() != null && templateKeys.contains(section.key())) {
                documentOrder.add(section.key());
            }
        }
        for (ParsedSection section : document.topLevelSections()) {
            if (section.key() == null || !templateKeys.contains(section.key())) {
                issues.add(StructureIssue.error(
                        "UNKNOWN_SECTION", "模板不包含章节：" + section.title(), section.headingLine(), section.key()));
            }
        }

        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            List<ParsedSection> found = document.sectionsByKey(rule.sectionKey());
            if (found.isEmpty()) {
                issues.add(StructureIssue.error(
                        "MISSING_SECTION", "缺少章节：" + rule.title(), null, rule.sectionKey()));
                continue;
            }
            if (found.size() > 1) {
                issues.add(StructureIssue.error(
                        "DUPLICATE_SECTION", "章节重复出现：" + rule.title(), found.get(1).headingLine(), rule.sectionKey()));
            }
            ParsedSection section = found.get(0);
            if (section.level() != SECTION_LEVEL) {
                issues.add(StructureIssue.error(
                        "SECTION_LEVEL_MISMATCH",
                        "章节 " + rule.title() + " 必须使用二级标题，当前为 " + section.level() + " 级",
                        section.headingLine(),
                        rule.sectionKey()));
            }
        }

        List<String> expectedOrder = template.orderedSections().stream()
                .map(TemplateVersion.SectionRule::sectionKey)
                .filter(documentOrder::contains)
                .toList();
        if (!documentOrder.equals(expectedOrder)) {
            issues.add(StructureIssue.error(
                    "SECTION_ORDER",
                    "章节顺序与模板不一致，实际顺序：" + documentOrder + "，期望顺序：" + expectedOrder,
                    null,
                    null));
        }
    }

    private Set<String> checkBodies(TemplateVersion template, MarkdownDocument document, List<StructureIssue> issues) {
        Set<String> definedEntryIds = new HashSet<>();
        Map<String, Integer> seenEntryIds = new HashMap<>();

        for (TemplateVersion.SectionRule rule : template.orderedSections()) {
            ParsedSection section = document.sectionByKey(rule.sectionKey()).orElse(null);
            if (section == null) {
                continue;
            }
            if (section.isBlank()) {
                issues.add(StructureIssue.error(
                        "SECTION_EMPTY", "章节内容为空：" + rule.title(), section.headingLine(), rule.sectionKey()));
                continue;
            }
            if (rule.requirement() == TemplateVersion.SectionRequirement.CONDITIONAL
                    && marksNotApplicable(section.body())
                    && !hasNotApplicableReason(section.body())) {
                issues.add(StructureIssue.error(
                        "NOT_APPLICABLE_REASON_MISSING",
                        "条件章节标记为不适用时必须说明原因：" + rule.title(),
                        section.headingLine(),
                        rule.sectionKey()));
            }
            if (rule.requiredFields().isEmpty()) {
                continue;
            }

            List<MarkdownHeading> entries = section.subHeadings().stream()
                    .filter(heading -> heading.level() == ENTRY_LEVEL)
                    .toList();
            if (entries.isEmpty()) {
                issues.add(StructureIssue.error(
                        "SECTION_ENTRIES_MISSING",
                        "章节 " + rule.title() + " 至少需要一个三级标题条目",
                        section.headingLine(),
                        rule.sectionKey()));
                continue;
            }
            for (MarkdownHeading entry : entries) {
                String entryId = entryId(entry);
                if (entryId.isEmpty()) {
                    issues.add(StructureIssue.error(
                            "ENTRY_ID_MISSING", "条目标题缺少编号", entry.line(), rule.sectionKey()));
                } else {
                    Integer firstLine = seenEntryIds.putIfAbsent(entryId, entry.line());
                    if (firstLine != null) {
                        issues.add(StructureIssue.error(
                                "DUPLICATE_ENTRY_ID",
                                "条目编号重复：" + entryId + "（首次出现于第 " + firstLine + " 行）",
                                entry.line(),
                                rule.sectionKey()));
                    } else {
                        definedEntryIds.add(entryId);
                    }
                }

                Map<String, String> fields = parseFields(entryBody(document, section, entry));
                List<String> missing = rule.requiredFields().stream()
                        .filter(field -> fields.get(field) == null || fields.get(field).isBlank())
                        .toList();
                if (!missing.isEmpty()) {
                    issues.add(StructureIssue.error(
                            "ENTRY_FIELD_MISSING",
                            "条目 " + (entryId.isEmpty() ? entry.text() : entryId) + " 缺少字段：" + String.join("、", missing),
                            entry.line(),
                            rule.sectionKey()));
                }
            }
        }
        return definedEntryIds;
    }

    private void checkReferences(
            MarkdownDocument document,
            Set<String> definedEntryIds,
            Set<String> knownRequirementIds,
            List<StructureIssue> issues) {
        for (TextLine line : document.visibleLines()) {
            Matcher matcher = REFERENCE.matcher(line.text());
            while (matcher.find()) {
                String reference = matcher.group(1);
                if (!definedEntryIds.contains(reference) && !knownRequirementIds.contains(reference)) {
                    issues.add(StructureIssue.error(
                            "DANGLING_REFERENCE", "引用了未定义的编号：[[" + reference + "]]", line.number(), null));
                }
            }
        }
    }

    private void checkEmbeddedContent(MarkdownDocument document, List<StructureIssue> issues) {
        for (TextLine line : document.visibleLines()) {
            if (DANGEROUS_CONTENT.matcher(line.text()).find()) {
                issues.add(StructureIssue.error(
                        "EMBEDDED_SCRIPT", "存在脚本、表单或不安全链接等异常嵌入内容", line.number(), null));
            } else if (HTML_COMMENT.matcher(line.text()).find()) {
                issues.add(StructureIssue.warning("HTML_COMMENT", "存在 HTML 注释，导出时会被忽略", line.number(), null));
            } else if (RAW_HTML.matcher(line.text()).find()) {
                issues.add(StructureIssue.warning("RAW_HTML", "存在原始 HTML 标签，导出时会被忽略", line.number(), null));
            }
        }
    }

    private void checkHeadingLevels(MarkdownDocument document, List<StructureIssue> issues) {
        List<MarkdownHeading> headings = document.headings();
        for (int index = 1; index < headings.size(); index++) {
            int previous = headings.get(index - 1).level();
            int current = headings.get(index).level();
            if (current > previous + 1) {
                issues.add(StructureIssue.warning(
                        "HEADING_LEVEL_SKIP",
                        "标题层级跳跃：从 " + previous + " 级直接到 " + current + " 级",
                        headings.get(index).line(),
                        null));
            }
        }
    }

    private void checkTemplateDeclaration(
            TemplateVersion template, MarkdownDocument document, List<StructureIssue> issues) {
        ParsedSection info = document.sectionByKey("document_info").orElse(null);
        if (info == null) {
            return;
        }
        String body = info.body();

        Matcher version = TEMPLATE_VERSION.matcher(body);
        if (!version.find()) {
            issues.add(StructureIssue.error(
                    "TEMPLATE_DECLARATION_MISSING", "文档信息缺少模板版本声明", info.headingLine(), "document_info"));
        } else if (!version.group(1).equals(template.version())) {
            issues.add(StructureIssue.error(
                    "TEMPLATE_VERSION_MISMATCH",
                    "声明的模板版本 " + version.group(1) + " 与指定版本 " + template.version() + " 不一致",
                    info.headingLine(),
                    "document_info"));
        }

        Matcher hash = TEMPLATE_HASH.matcher(body);
        if (!hash.find()) {
            issues.add(StructureIssue.error(
                    "TEMPLATE_DECLARATION_MISSING", "文档信息缺少模板哈希声明", info.headingLine(), "document_info"));
        } else if (!hash.group(1).equals(template.sha256().hex())) {
            issues.add(StructureIssue.error(
                    "TEMPLATE_HASH_MISMATCH",
                    "声明的模板哈希与指定模板版本 " + template.version() + " 不一致",
                    info.headingLine(),
                    "document_info"));
        }
    }

    private static String entryId(MarkdownHeading entry) {
        String text = entry.text().trim();
        if (text.isEmpty()) {
            return "";
        }
        return text.split("\\s+")[0];
    }

    private static String entryBody(MarkdownDocument document, ParsedSection section, MarkdownHeading entry) {
        int endLine = section.endLine();
        for (MarkdownHeading heading : document.headings()) {
            if (heading.line() > entry.line()) {
                endLine = heading.line();
                break;
            }
        }
        List<String> lines = document.lines();
        int from = entry.line();
        int to = Math.min(endLine - 1, lines.size());
        return from >= to ? "" : String.join("\n", lines.subList(from, to));
    }

    private static Map<String, String> parseFields(String body) {
        Map<String, String> fields = new HashMap<>();
        for (String line : body.split("\n")) {
            Matcher matcher = BULLET_FIELD.matcher(line);
            if (matcher.matches()) {
                fields.putIfAbsent(matcher.group(1).trim(), matcher.group(2).trim());
            }
        }
        return fields;
    }

    private static boolean marksNotApplicable(String body) {
        for (String line : body.split("\n")) {
            String normalized = line.replaceFirst("^\\s*[-*+]?\\s*\\**\\s*", "").trim();
            if (NOT_APPLICABLE_START.matcher(normalized).find()) {
                return true;
            }
        }
        return false;
    }

    private static boolean hasNotApplicableReason(String body) {
        if (REASON_LINE.matcher(body).find()) {
            return true;
        }
        for (String line : body.split("\n")) {
            String normalized = line.replaceFirst("^\\s*[-*+]?\\s*\\**\\s*", "").trim();
            Matcher matcher = NOT_APPLICABLE_START.matcher(normalized);
            if (matcher.find()) {
                String remainder = normalized.substring(matcher.end())
                        .replaceFirst("^[\\s:：,，;；、。]+", "")
                        .replaceFirst("^(原因|理由)\\s*[:：]?\\s*", "")
                        .trim();
                if (remainder.length() >= 2) {
                    return true;
                }
            }
        }
        return false;
    }
}