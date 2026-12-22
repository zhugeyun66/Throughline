package io.throughline.application.template;

import io.throughline.artifact.TemplateVersion;
import io.throughline.artifact.TemplateVersion.SectionRequirement;
import io.throughline.artifact.TemplateVersion.SectionRule;
import java.time.Instant;
import java.util.List;

/**
 * 技术方案 §8.2 推荐的标准 PRD 模板骨架。
 *
 * <p>必填章节始终出现；条件章节不适用时保留标题并写明“不适用”和原因。
 */
public final class StandardPrdTemplate {

    /** 模板版本。 */
    public static final String VERSION = "TPL-v1.0";

    /** 功能需求条目必须具备的字段。 */
    public static final List<String> FUNCTIONAL_FIELDS =
            List.of("编号", "来源", "优先级", "前置条件", "主流程", "规则", "异常", "验收", "依赖");

    private StandardPrdTemplate() {
    }

    /** 发布标准模板。 */
    public static TemplateVersion publish(Instant now) {
        return TemplateVersion.publish(
                "prd-standard",
                VERSION,
                "# 标准 PRD 骨架",
                List.of(
                        rule("document_info", "文档信息", SectionRequirement.REQUIRED, 0, null, List.of()),
                        rule("background_goals", "背景与目标", SectionRequirement.REQUIRED, 1, null, List.of()),
                        rule("users_scenarios", "用户与场景", SectionRequirement.REQUIRED, 2, null, List.of()),
                        rule("scope", "范围边界", SectionRequirement.REQUIRED, 3, null, List.of()),
                        rule("solution_overview", "总体方案", SectionRequirement.REQUIRED, 4, null, List.of()),
                        rule("functional_requirements", "功能需求", SectionRequirement.REQUIRED, 5, null, FUNCTIONAL_FIELDS),
                        rule("business_rules_states", "业务规则与状态", SectionRequirement.REQUIRED, 6, null, List.of()),
                        rule("data_integrations", "数据与集成", SectionRequirement.CONDITIONAL, 7,
                                "涉及外部系统或数据迁移时", List.of()),
                        rule("non_functional", "非功能要求", SectionRequirement.REQUIRED, 8, null, List.of()),
                        rule("exceptions_boundaries", "异常与边界", SectionRequirement.REQUIRED, 9, null, List.of()),
                        rule("risks_assumptions", "风险、假设与依赖", SectionRequirement.REQUIRED, 10, null, List.of()),
                        rule("open_questions", "未决事项", SectionRequirement.REQUIRED, 11, null, List.of()),
                        rule("change_history", "变更记录", SectionRequirement.REQUIRED, 12, null, List.of())),
                "写作规范：条目写作三级标题，字段写作 `- 字段：值`，交叉引用写作 [[编号]]；"
                        + "缺失事实写入假设或未决事项，不得编造成确定规则。",
                "示例 PRD",
                List.of("必备章节齐全", "条件章节不适用需说明原因", "编号不重复", "引用有效"),
                "首次发布",
                null,
                now);
    }

    /** 文档信息章节必须声明的模板版本与哈希。 */
    public static String declaration(TemplateVersion template) {
        return "- 模板版本：" + template.version() + "\n- 模板哈希：" + template.sha256().hex();
    }

    private static SectionRule rule(
            String key, String title, SectionRequirement requirement, int order, String condition, List<String> fields) {
        return new SectionRule(key, title, requirement, order, condition, fields);
    }
}
