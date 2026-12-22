package io.throughline.template.export;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.throughline.artifact.ArtifactType;
import io.throughline.artifact.ArtifactVersion;
import io.throughline.artifact.Decision;
import io.throughline.artifact.ReviewFinding;
import io.throughline.workflow.ActorRole;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 导出器测试：允许列表清洗、可追溯版本信息、评审摘要单独导出（技术方案 §7.8、§15）。
 */
class ExportTest {

    private static final Instant NOW = Instant.parse("2026-12-22T00:00:00Z");
    private static final Instant EARLIER = Instant.parse("2026-12-21T10:00:00Z");
    private static final String HASH = "a".repeat(64);

    // ---- MarkdownSanitizer ----

    @Test
    void stripsHtmlCommentsAcrossLinesAndKeepsCodeFencesVerbatim() {
        String input = """
                # 标题
                <!-- 隐藏的内部说明
                第二行 -->
                正文 <span class="x">保留文字</span>
                ```html
                <script>alert(1)</script>
                ```
                ~~~
                <img src=x onerror=alert(1)>
                ~~~
                """;

        String sanitized = MarkdownSanitizer.sanitize(input);

        assertThat(sanitized).doesNotContain("隐藏的内部说明", "第二行", "<span", "<object");
        assertThat(sanitized).contains("正文 保留文字");
        assertThat(sanitized).contains("<script>alert(1)</script>");
        assertThat(sanitized).contains("<img src=x onerror=alert(1)>");
    }

    @Test
    void stripsRawHtmlTagsAndUnsafeAutolinks() {
        String input = String.join("\n",
                "<div onclick=alert(1)>块</div>",
                "<img src=x onerror=alert(1)>",
                "<javascript:alert(1)>",
                "<https://example.com/a> <mailto:dev@example.com> <dev@example.com>",
                "比较 a < b 的情况",
                "结尾 <");

        String sanitized = MarkdownSanitizer.sanitize(input);

        assertThat(sanitized).doesNotContain("<div", "<img", "<javascript");
        assertThat(sanitized).contains("块");
        assertThat(sanitized).contains("<https://example.com/a>");
        assertThat(sanitized).contains("<mailto:dev@example.com>");
        assertThat(sanitized).contains("<dev@example.com>");
        assertThat(sanitized).contains("a &lt; b");
        assertThat(sanitized).contains("结尾 &lt;");
    }

    @Test
    void appliesLinkAllowListWithBracketAndParenthesisMatching() {
        String input = String.join("\n",
                "[文档](https://example.com/a?b=1#c)",
                "[相对](./docs/a.md) [锚点](#section) [邮件](mailto:a@b.com)",
                "![图](https://example.com/a.png)",
                "[点我](javascript:alert(1))",
                "[大写](JaVaScRiPt:alert(1))",
                "[嵌套](java(script):alert(1))",
                "[数据](data:text/html,<script>alert(1)</script>)",
                "[脚本](vbscript:msgbox(1))",
                "[协议相对](//evil.example/x)",
                "[文件](file:///etc/passwd)",
                "![空](data:image/png;base64,AAAA)",
                "[含空格](http://exa mple.com)",
                "[带标题](https://example.com \"标题\")");

        String sanitized = MarkdownSanitizer.sanitize(input);

        assertThat(sanitized).contains("[文档](https://example.com/a?b=1#c)", "[相对](./docs/a.md)",
                "[锚点](#section)", "[邮件](mailto:a@b.com)", "![图](https://example.com/a.png)",
                "[带标题](https://example.com \"标题\")");
        assertThat(sanitized).doesNotContain("javascript:", "JaVaScRiPt", "data:text/html", "vbscript:",
                "//evil.example", "file:///", "data:image");
        assertThat(sanitized).contains("点我", "大写", "嵌套", "数据", "脚本", "协议相对", "文件");
        assertThat(sanitized).contains("空").doesNotContain("空]");
        assertThat(sanitized).contains("[含空格]");
        assertThat(MarkdownSanitizer.sanitize("\\[转义](javascript:alert(1))"))
                .isEqualTo("\\[转义](javascript:alert(1))");
        assertThat(MarkdownSanitizer.sanitize("[[内层](javascript:alert(1))](https://example.com)"))
                .isEqualTo("[内层](https://example.com)");
        assertThat(MarkdownSanitizer.sanitize("![图 <b>x</b>](https://example.com/a.png)"))
                .isEqualTo("![图 x](https://example.com/a.png)");
    }

    @Test
    void replacesUnsafeImageWithAltTextOrPlaceholder() {
        assertThat(MarkdownSanitizer.sanitize("![危险图](javascript:alert(1))")).isEqualTo("危险图");
        assertThat(MarkdownSanitizer.sanitize("![](data:text/html,x)")).isEqualTo("图片");
        assertThat(MarkdownSanitizer.sanitize("[无目标]()")).isEqualTo("无目标");
        assertThat(MarkdownSanitizer.sanitize("[目标](<>)")).isEqualTo("目标");
    }

    @Test
    void dropsUnsafeReferenceDefinitionsAndKeepsSafeOnes() {
        String input = String.join("\n",
                "[安全][a] 与 [危险][b]",
                "[a]: https://example.com/x",
                "[b]: javascript:alert(1)",
                "  [c]: <java\tscript:alert(1)>");

        String sanitized = MarkdownSanitizer.sanitize(input);

        assertThat(sanitized).contains("[a]: https://example.com/x");
        assertThat(sanitized).doesNotContain("[b]:");
        assertThat(sanitized).doesNotContain("[c]:");
        assertThat(sanitized).contains("[危险][b]");
    }

    @Test
    void tinyAndMalformedInputsAreHandled() {
        assertThat(MarkdownSanitizer.sanitize("")).isEmpty();
        assertThat(MarkdownSanitizer.sanitize("普通文本\r\n第二行\r第三行"))
                .isEqualTo("普通文本\n第二行\n第三行");
        assertThat(MarkdownSanitizer.sanitize("````\n代码\n```\n仍为代码\n````"))
                .contains("仍为代码");
        assertThat(MarkdownSanitizer.sanitize("`inline` 与 <b>粗</b>")).isEqualTo("`inline` 与 粗");
        assertThat(MarkdownSanitizer.sanitize("未闭合标签 <div class=x")).isEqualTo("未闭合标签 &lt;div class=x");
        assertThat(MarkdownSanitizer.sanitize("<> 空")).isEqualTo(" 空");
        assertThat(MarkdownSanitizer.sanitize("```code```")).isEqualTo("```code```");
    }

    @Test
    void plainTextNeutralizesMarkdownAndHtml() {
        String plain = MarkdownSanitizer.plainText(
                "缺少超时分支 <!-- 注释 --> <script>alert(1)</script> [点我](javascript:alert(1))\n第二行\t含"
                        + (char) 1 + "控制符  # 标题 | 表格 * 星号");

        assertThat(plain).doesNotContain("<!--", "<script>", "[点我](javascript:", "注释");
        assertThat(plain).contains("缺少超时分支", "点我", "第二行 含控制符");
        assertThat(plain).contains("\\[点我\\]", "\\# 标题", "\\| 表格", "\\* 星号");
        assertThat(MarkdownSanitizer.plainText(null)).isEmpty();
        assertThat(MarkdownSanitizer.plainText("  多   个   空格 ")).isEqualTo("多 个 空格");
        assertThat(MarkdownSanitizer.plainText("未闭合 <!-- 注释")).isEqualTo("未闭合");
    }

    // ---- PrdMarkdownExporter ----

    @Test
    void prdExportInsertsTraceableMetadataAfterTitleAndSanitizesBody() {
        String prd = """
                # 示例产品 PRD

                <!-- 作者私有说明 -->
                ## 背景与目标 {#background_goals}

                正文 <span>保留</span> [安全链接](https://example.com) [坏链接](javascript:alert(1))
                """;
        ExportMetadata metadata = metadata();

        String exported = PrdMarkdownExporter.export(prd, metadata);

        assertThat(exported).startsWith("# 示例产品 PRD\n\n> **导出信息**\n");
        assertThat(exported).contains("> - PRD 版本：PRD-v1.1");
        assertThat(exported).contains("> - 需求基线版本：REQ-v1.0");
        assertThat(exported).contains("> - 模板版本：TPL-v1.0");
        assertThat(exported).contains("> - 导出时间：2026-12-22T00:00:00Z");
        assertThat(exported).contains("> - 内容 SHA-256：" + HASH);
        assertThat(exported).contains("## 背景与目标 {#background_goals}");
        assertThat(exported).contains("正文 保留 [安全链接](https://example.com) 坏链接");
        assertThat(exported).doesNotContain("作者私有说明", "<span>", "javascript:");
        assertThat(PrdMarkdownExporter.export(prd, metadata)).isEqualTo(exported);
    }

    @Test
    void prdExportPrependsMetadataWhenTitleMissingAndIgnoresBlankTitle() {
        String exported = PrdMarkdownExporter.export("# \n## 章节 {#scope}\n正文", metadata());
        assertThat(exported).startsWith("> **导出信息**");

        String withTitle = PrdMarkdownExporter.export("## 章节\n正文\n# 迟到标题", metadata());
        assertThat(withTitle).contains("> **导出信息**");
        assertThat(withTitle.indexOf("> **导出信息**")).isGreaterThan(withTitle.indexOf("# 迟到标题"));

        assertThatThrownBy(() -> PrdMarkdownExporter.export(null, metadata()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> PrdMarkdownExporter.export("x", null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void exportMetadataRejectsBlankFields() {
        ArtifactVersion version = ArtifactVersion.parse("PRD-v1.0");
        assertThatThrownBy(() -> new ExportMetadata(null, "REQ-v1.0", "TPL-v1.0", NOW, HASH))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ExportMetadata(version, " ", "TPL-v1.0", NOW, HASH))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExportMetadata(version, "REQ-v1.0", null, NOW, HASH))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ExportMetadata(version, "REQ-v1.0", "TPL-v1.0", null, HASH))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ExportMetadata(version, "REQ-v1.0", "TPL-v1.0", NOW, ""))
                .isInstanceOf(IllegalArgumentException.class);
    }

    // ---- ReviewSummaryExporter ----

    @Test
    void reviewSummaryRendersFindingsByVersionAndDecisionsInDeterministicOrder() {
        ArtifactVersion v10 = ArtifactVersion.parse("PRD-v1.0");
        ArtifactVersion v11 = ArtifactVersion.parse("PRD-v1.1");
        ReviewFinding resolved = new ReviewFinding(
                "R-1", ReviewFinding.Type.MISSING_EXCEPTION, ReviewFinding.Severity.MAJOR,
                Set.of("F-1"), "PRD 依据 <b>x</b>", "缺少超时分支 [点我](javascript:alert(1))",
                "补充规则", ReviewFinding.Status.RESOLVED, "已补充超时提示", EARLIER, EARLIER);
        ReviewFinding minor = new ReviewFinding(
                "R-2", ReviewFinding.Type.AMBIGUITY, ReviewFinding.Severity.MINOR,
                Set.of(), null, "描述如何", null, ReviewFinding.Status.WITHDRAWN, "作者已澄清", EARLIER, EARLIER);
        Map<ArtifactVersion, List<ReviewFinding>> findings = new LinkedHashMap<>();
        findings.put(v11, List.of(resolved, minor));
        findings.put(v10, List.of());

        Decision approved = new Decision(
                "D-1", Decision.Type.BASELINE_CHANGE, "扩大范围", "用户确认", Set.of("F-1"), null,
                Decision.Status.APPROVED, "owner-1", ActorRole.PRODUCT_DECISION_MAKER, EARLIER, EARLIER.plusSeconds(5));
        Decision pending = new Decision(
                "D-2", Decision.Type.DISPUTE_RULING, "争议待定", null, Set.of(), null,
                Decision.Status.PENDING, null, null, NOW, null);

        String rendered = ReviewSummaryExporter.render(new ReviewSummaryExporter.Input(
                v11, "REQ-v1.0", "TPL-v1.0", NOW, findings, List.of(pending, approved)));

        assertThat(rendered).startsWith("# 评审摘要\n\n> **导出信息**");
        assertThat(rendered).contains("> - 导出 PRD 版本：PRD-v1.1", "> - 需求基线版本：REQ-v1.0",
                "> - 模板版本：TPL-v1.0", "> - 导出时间：2026-12-22T00:00:00Z");
        assertThat(rendered).contains("### PRD-v1.1", "**R-1**（MAJOR / MISSING_EXCEPTION / RESOLVED）",
                "  - 关联需求：F-1", "  - 问题说明：缺少超时分支", "  - 修订建议：补充规则",
                "  - 处理结论：已补充超时提示", "  - PRD 依据：PRD 依据");
        assertThat(rendered.indexOf("R-1")).isLessThan(rendered.indexOf("R-2"));
        assertThat(rendered).doesNotContain("[点我](javascript:", "PRD 依据 <b>");
        assertThat(rendered.indexOf("D-1")).isLessThan(rendered.indexOf("D-2"));
        assertThat(rendered).contains("**D-1**（BASELINE_CHANGE / APPROVED）", "摘要：扩大范围",
                "依据：用户确认", "关联需求：F-1", "决定人：owner-1（PRODUCT_DECISION_MAKER）");
        assertThat(rendered).contains("**D-2**（DISPUTE_RULING / PENDING）", "摘要：争议待定");
        assertThat(rendered).contains("## 评审问题", "## 用户决策").doesNotContain("### PRD-v1.0");
    }

    @Test
    void reviewSummaryShowsEmptyMarkersWhenNothingToReport() {
        String rendered = ReviewSummaryExporter.render(new ReviewSummaryExporter.Input(
                ArtifactVersion.parse("PRD-v1.0"), "REQ-v1.0", "TPL-v1.0", NOW, Map.of(), List.of()));

        assertThat(rendered).contains("无评审问题。", "无用户决策。");
        assertThat(rendered).endsWith("\n");
        assertThat(rendered).doesNotContain("### ");
    }

    @Test
    void reviewSummaryInputValidation() {
        ArtifactVersion version = ArtifactVersion.parse("PRD-v1.0");
        assertThatThrownBy(() -> new ReviewSummaryExporter.Input(null, "REQ", "TPL", NOW, Map.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
        assertThatThrownBy(() -> new ReviewSummaryExporter.Input(version, "", "TPL", NOW, Map.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewSummaryExporter.Input(version, "REQ", null, NOW, Map.of(), List.of()))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new ReviewSummaryExporter.Input(version, "REQ", "TPL", null, Map.of(), List.of()))
                .isInstanceOf(NullPointerException.class);
        ReviewSummaryExporter.Input input = new ReviewSummaryExporter.Input(
                version, "REQ", "TPL", NOW, null, null);
        assertThat(input.findingsByPrdVersion()).isEmpty();
        assertThat(input.decisions()).isEmpty();
        Map<ArtifactVersion, List<ReviewFinding>> withNull = new LinkedHashMap<>();
        withNull.put(version, null);
        assertThat(new ReviewSummaryExporter.Input(version, "REQ", "TPL", NOW, withNull, new ArrayList<>())
                .findingsByPrdVersion().get(version)).isEmpty();
        assertThat(ReviewSummaryExporter.render(input)).contains("无评审问题。", "无用户决策。");
    }

    private static ExportMetadata metadata() {
        return new ExportMetadata(
                ArtifactVersion.parse("PRD-v1.1"), "REQ-v1.0", "TPL-v1.0", NOW, HASH);
    }
}
